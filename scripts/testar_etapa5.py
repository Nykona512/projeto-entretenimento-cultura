"""Teste real da carta secreta, no Compose local. Python 3.10+; sem pip.
ATENÇÃO: para/reinicia RabbitMQ e reinicia a API. Use apenas em desenvolvimento.
"""
import base64
import json
import subprocess
import time
from datetime import datetime, timedelta
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen
from uuid import uuid4

from testar_etapa3 import expect, http, pedido, page

TAG = 'N3-mensageria-' + uuid4().hex[:12]


def compose(*args):
    result = subprocess.run(['docker', 'compose', *args], check=True,
                            capture_output=True, text=True, encoding='utf-8', errors='replace', timeout=120)
    return result.stdout.strip()


def sql(query):
    return compose('exec', '-T', 'postgres', 'psql', '-X', '-qAt', '-v', 'ON_ERROR_STOP=1',
                   '-U', 'projeto', '-d', 'projeto', '-c', query)


def eventos(sessao):
    return json.loads(sql(f"""SELECT coalesce(json_agg(row_to_json(t) ORDER BY t.id), '[]'::json)
        FROM (SELECT o.id, o.publicado_em, o.tentativas, p.processado_em FROM evento_outbox o
              LEFT JOIN evento_processado p ON p.evento_id=o.id WHERE o.sessao_id={int(sessao)}) t"""))


def projecao(sessao):
    raw = sql(f'SELECT row_to_json(e) FROM sessao_estatisticas e WHERE sessao_id={int(sessao)}')
    return json.loads(raw) if raw else None


def aguardar(descricao, fn, timeout=120):
    limite = time.monotonic() + timeout
    ultimo = None
    while time.monotonic() < limite:
        try:
            ultimo = fn()
            if ultimo:
                return ultimo
        except (URLError, ConnectionError, TimeoutError) as e:
            ultimo = str(e)
        time.sleep(1)
    raise AssertionError(f'Tempo esgotado: {descricao}. Último resultado: {ultimo}')


def aguardar_api():
    aguardar('API disponível', lambda: http('GET', '/filmes?size=1')[0] == 200)


def conferir(sessao, inteiras, meias, receita, capacidade=10):
    def pronto():
        ev = eventos(sessao)
        p = projecao(sessao)
        if not ev or not all(e['publicado_em'] and e['processado_em'] for e in ev) or not p:
            return False
        return p if (p['capacidade'], p['ingressos_vendidos'], p['ingressos_inteira'],
                     p['ingressos_meia'], p['receita_total']) == (
                         capacidade, inteiras + meias, inteiras, meias, receita) else False
    return aguardar(f'projeção e eventos confirmados da sessão {sessao}', pronto)


def publicar_duplicado(evento_id, sessao):
    # API administrativa somente para injetar uma reentrega de teste;
    # o fluxo normal da aplicação usa AMQP e publisher confirms.
    body = json.dumps({'properties': {'content_type': 'application/json', 'delivery_mode': 2,
                                      'message_id': str(evento_id)},
                       'routing_key': 'sessao.estatisticas.atualizar',
                       'payload': json.dumps({'eventoId': evento_id, 'sessaoId': sessao}),
                       'payload_encoding': 'string'}).encode()
    auth = base64.b64encode(b'cinema:cinema-local').decode()
    url = 'http://localhost:15672/api/exchanges/%2F/cinema.eventos/publish'
    for method in ('PUT', 'POST'):
        req = Request(url, data=body, method=method,
                      headers={'Authorization': 'Basic ' + auth, 'Content-Type': 'application/json'})
        try:
            with urlopen(req, timeout=15) as res:
                assert json.load(res)['routed'], 'Mensagem de teste sem rota'
                return
        except HTTPError as e:
            if method == 'PUT' and e.code == 405:
                continue
            raise
    raise AssertionError('Não foi possível publicar duplicata de teste')


def main():
    f = r = None
    broker_parado = False
    try:
        aguardar_api()
        f = expect('POST', '/filmes', 201, {'titulo': TAG, 'duracaoMinutos': 90})['id']
        r = expect('POST', '/salas', 201, {'nome': TAG, 'capacidade': 10})['id']
        inicio = datetime.now().replace(microsecond=0) + timedelta(days=30)
        dados = {'filmeId': f, 'salaId': r, 'inicio': inicio.isoformat(), 'precoInteira': 30}
        a = expect('POST', '/sessoes', 201, dados)['id']
        b = expect('POST', '/sessoes', 201, {**dados, 'inicio': (inicio + timedelta(hours=3)).isoformat()})['id']
        conferir(a, 0, 0, 0)
        conferir(b, 0, 0, 0)
        print('OK: eventos de criação das sessões publicados e consumidos')
        p = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA', 'MEIA'))
        pid = p['id']
        conferir(a, 1, 1, 45)
        print('OK: compra, publicação confirmada e projeção persistida')
        antes = eventos(a)
        expect('PUT', f'/pedidos/{pid}', 400, pedido(a, *(['MEIA'] * 5)))
        assert [x['id'] for x in eventos(a)] == [x['id'] for x in antes]
        assert expect('GET', f'/pedidos/{pid}', 200) == p
        print('OK: rollback de compra inválida não gera evento')
        extra = expect('POST', '/ingressos', 201, {'pedidoId': pid, 'tipo': 'INTEIRA'})['id']
        conferir(a, 2, 1, 75)
        expect('PUT', f'/ingressos/{extra}', 200, {'tipo': 'MEIA'})
        conferir(a, 1, 2, 60)
        expect('DELETE', f'/ingressos/{extra}', 204)
        conferir(a, 1, 1, 45)
        print('OK: emissão, edição e exclusão individual de ingresso')
        expect('PUT', f'/pedidos/{pid}', 200, pedido(b, 'INTEIRA', 'MEIA'))
        conferir(a, 0, 0, 0)
        conferir(b, 1, 1, 45)
        expect('DELETE', f'/pedidos/{pid}', 204)
        conferir(b, 0, 0, 0)
        print('OK: transferência entre sessões e cancelamento do pedido')

        # Desliga o broker antes de enviar uma nova compra; não altera o banco diretamente.
        broker_parado = True
        compose('stop', 'rabbitmq')
        ids_antes = {e['id'] for e in eventos(a)}
        p2 = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA', 'INTEIRA'))
        novos = [e for e in eventos(a) if e['id'] not in ids_antes]
        assert len(novos) == 1 and novos[0]['publicado_em'] is None and novos[0]['processado_em'] is None, novos
        eid = novos[0]['id']
        assert projecao(a)['ingressos_vendidos'] == 0
        assert expect('GET', f"/pedidos/{p2['id']}", 200) == p2
        aguardar('tentativa de publicação durante indisponibilidade',
                 lambda: any(e['id'] == eid and e['tentativas'] > 0 for e in eventos(a)))
        print('OK: API compra com broker desligado, evento pendente e tentativa registrada')
        c = expect('POST', '/sessoes', 201, {**dados, 'inicio': (inicio + timedelta(hours=6)).isoformat()})['id']
        expect('DELETE', f'/sessoes/{c}', 204)
        assert projecao(c) is None and len(eventos(c)) == 1
        compose('restart', 'api')
        aguardar_api()
        assert expect('GET', f"/pedidos/{p2['id']}", 200) == p2
        assert any(e['id'] == eid and e['publicado_em'] is None for e in eventos(a))
        print('OK: evento e pedido sobrevivem ao reinício da API sem broker')
        compose('start', 'rabbitmq')
        broker_parado = False
        snapshot = conferir(a, 2, 0, 60)
        recibo = next(e for e in eventos(a) if e['id'] == eid)['processado_em']
        print('OK: recuperação do broker e processamento de evento pendente')
        aguardar('evento de sessão excluída processado',
                 lambda: all(e['publicado_em'] and e['processado_em'] for e in eventos(c)) and bool(eventos(c)))
        assert projecao(c) is None
        print('OK: evento atrasado não recria sessão excluída')
        publicar_duplicado(eid, a)
        aguardar('log de reentrega ignorada',
                 lambda: f'Consumer: evento {eid} duplicado ignorado.' in compose('logs', '--no-color', 'api'))
        assert next(e for e in eventos(a) if e['id'] == eid)['processado_em'] == recibo
        assert projecao(a) == snapshot
        print('OK: mensagem duplicada consumida sem alterar recibo ou projeção')
        expect('DELETE', f"/pedidos/{p2['id']}", 204)
        conferir(a, 0, 0, 0)
        expect('DELETE', f'/sessoes/{a}', 204)
        assert projecao(a) is None
        print('OK: projeção removida ao excluir sessão')
        print('Todos os testes da etapa 5 passaram. Limpando dados de teste...')
    finally:
        if broker_parado:
            compose('start', 'rabbitmq')
        if f is not None:
            for s in page('sessoes', filmeId=f)['content']:
                for p in page('pedidos', sessaoId=s['id'])['content']:
                    expect('DELETE', f"/pedidos/{p['id']}", 204)
                expect('DELETE', f"/sessoes/{s['id']}", 204)
            expect('DELETE', f'/filmes/{f}', 204)
        if r is not None:
            expect('DELETE', f'/salas/{r}', 204)
        print('Fim da limpeza. Eventos/recibos técnicos são preservados para auditoria.')


if __name__ == '__main__':
    main()
