"""Validação integrada N3. Python 3.10+, Docker Compose, somente desenvolvimento.
Executa etapas 3–6, casos de limite e, com --recriar, recria os containers sem apagar volumes.
"""
import argparse
import os
from pathlib import Path
import subprocess
import sys
from datetime import datetime, timedelta
from decimal import Decimal
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[1]


def executar(*args):
    print('\n>>>', ' '.join(map(str, args)), flush=True)
    env = os.environ.copy()
    # As verificações das etapas anteriores usam assert e endereços locais.
    env.pop('PYTHONOPTIMIZE', None)
    env['PYTHONUNBUFFERED'] = '1'
    env.update(CINEMA_API_URL='http://localhost:8080',
               CINEMA_RABBITMQ_URL='http://localhost:15672',
               CINEMA_RABBITMQ_USER='cinema', CINEMA_RABBITMQ_PASSWORD='cinema-local')
    subprocess.run(list(args), cwd=ROOT, env=env, check=True)


def verificar_contrato(e3):
    contrato = e3.expect('GET', '/v3/api-docs', 200)
    esperadas = {(f'/{r}', m) for r in ('filmes', 'salas', 'sessoes', 'pedidos', 'ingressos')
                 for m in ('get', 'post')}
    esperadas |= {(f'/{r}/{{id}}', m) for r in ('filmes', 'salas', 'sessoes', 'pedidos', 'ingressos')
                  for m in ('get', 'put', 'delete')}
    esperadas.add(('/sessoes/{id}/estatisticas', 'get'))
    reais = {(p, m) for p, item in contrato['paths'].items() for m in item
             if m in ('get', 'post', 'put', 'delete', 'patch', 'head', 'options', 'trace')}
    assert esperadas <= reais, f'Operações ausentes: {esperadas - reais}'
    for r in ('filmes', 'salas', 'sessoes', 'pedidos', 'ingressos'):
        e3.expect('GET', f'/{r}/0', 404)
        p = e3.expect('GET', f'/{r}?page=0&size=999', 200)
        assert p['size'] == 200, p['size']
    print('OK: 26 operações esperadas, 404 dos cinco recursos e limite de paginação', flush=True)


def limites(e3, e5, e6, recriar):
    expect, pedido, page = e3.expect, e3.pedido, e3.page
    tag = 'N3-final-' + uuid4().hex[:12]
    f = None
    salas = []
    stack_interrompida = False
    try:
        erro = expect('POST', '/filmes', 400, {'titulo': ' ', 'duracaoMinutos': 0})
        assert {'titulo', 'duracaoMinutos'} <= {x['campo'] for x in erro['campos']}, erro
        expect('POST', '/salas', 400, {'nome': tag, 'capacidade': 0})
        f = expect('POST', '/filmes', 201, {'titulo': tag, 'duracaoMinutos': 90})['id']
        for capacidade in (1, 5):
            salas.append(expect('POST', '/salas', 201, {'nome': f'{tag}-{capacidade}', 'capacidade': capacidade})['id'])
        inicio = datetime.now().replace(microsecond=0) + timedelta(days=30)
        dados = {'filmeId': f, 'salaId': salas[0], 'inicio': inicio.isoformat(), 'precoInteira': 0.03}
        for preco in (0, -1, 0.001, 100000000):
            expect('POST', '/sessoes', 400, {**dados, 'precoInteira': preco})
        expect('POST', '/sessoes', 404, {**dados, 'filmeId': 9223372036854775807})
        a = expect('POST', '/sessoes', 201, dados)['id']
        b = expect('POST', '/sessoes', 201, {**dados, 'salaId': salas[1]})['id']
        print('OK: Bean Validation de campos e preço; mesmo horário em salas diferentes', flush=True)

        # Empate na ordenação por início deve ser resolvido pelo ID, inclusive entre páginas.
        p0 = page('sessoes', filmeId=f, sort='inicio,asc', size=1, page=0)
        p1 = page('sessoes', filmeId=f, sort='inicio,asc', size=1, page=1)
        assert p0['totalElements'] == p1['totalElements'] == 2
        assert [p0['content'][0]['id'], p1['content'][0]['id']] == sorted([a, b])
        assert p0['first'] and not p0['last'] and not p1['first'] and p1['last']
        expect('GET', '/sessoes?inicioDe=2030-01-02T00:00:00&inicioAte=2030-01-01T00:00:00', 400)
        expect('GET', '/pedidos?dataDe=2030-01-02T00:00:00&dataAte=2030-01-01T00:00:00', 400)
        print('OK: desempate estável entre páginas e intervalos de filtro inválidos', flush=True)

        e6.conferir(a, 1, 0, 0, '0', '0')
        e6.conferir(b, 5, 0, 0, '0', '0')
        e5.conferir(a, 0, 0, 0, capacidade=1)
        antes = e5.eventos(a)
        for body in (pedido(a), {'sessaoId': a, 'ingressos': [None]}, {'sessaoId': a, 'ingressos': [{}]}, pedido(a, 'MEIA')):
            expect('POST', '/pedidos', 400, body)
        assert e5.eventos(a) == antes and page('pedidos', sessaoId=a)['totalElements'] == 0
        pa = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA'))
        expect('POST', '/pedidos', 400, pedido(a, 'INTEIRA'))
        e6.conferir(a, 1, 1, 0, '100', '0.03')
        print('OK: sala de um lugar, cota zero, capacidade exata e validação de itens', flush=True)

        pb = expect('POST', '/pedidos', 201, pedido(b, 'MEIA', 'MEIA', 'INTEIRA', 'INTEIRA', 'INTEIRA'))
        assert Decimal(str(pb['valorTotal'])) == Decimal('0.13'), pb
        assert all(Decimal(str(i['valor'])) == Decimal('0.02') for i in pb['ingressos'] if i['tipo'] == 'MEIA')
        e6.conferir(b, 5, 3, 2, '100', '0.13')
        e5.conferir(b, 3, 2, 0.13, capacidade=5)
        ids = e5.eventos(b)
        expect('PUT', f"/ingressos/{pb['ingressos'][-1]['id']}", 400, {'tipo': 'MEIA'})
        assert e5.eventos(b) == ids and expect('GET', f"/pedidos/{pb['id']}", 200) == pb
        # Uma atualização idempotente do tipo existente não cria evento novo.
        i = pb['ingressos'][0]
        expect('PUT', f"/ingressos/{i['id']}", 200, {'tipo': i['tipo']})
        assert e5.eventos(b) == ids
        print('OK: meia-entrada de preço ímpar, cota de 40%, rollback e alteração sem efeito', flush=True)

        c = expect('POST', '/sessoes', 201, {**dados, 'salaId': salas[1],
                   'inicio': (inicio + timedelta(hours=3)).isoformat(), 'precoInteira': 99999999.99})['id']
        e6.conferir(c, 5, 0, 0, '0', '0')
        e5.conferir(c, 0, 0, 0, capacidade=5)
        antes = e5.eventos(c)
        expect('POST', '/pedidos', 400, pedido(c, 'INTEIRA', 'INTEIRA'))
        assert e5.eventos(c) == antes and page('ingressos', sessaoId=c)['totalElements'] == 0
        d = expect('POST', '/sessoes', 201, {**dados, 'inicio': (inicio - timedelta(days=60)).isoformat()})['id']
        e6.conferir(d, 1, 0, 0, '0', '0')
        e5.conferir(d, 0, 0, 0, capacidade=1)
        antes = e5.eventos(d)
        expect('POST', '/pedidos', 400, pedido(d, 'INTEIRA'))
        assert e5.eventos(d) == antes
        print('OK: rollback por limite monetário e compra em sessão já iniciada', flush=True)

        if recriar:
            # Espera os ACKs e recibos antes de comparar o estado após a recriação.
            e5.conferir(a, 1, 0, 0.03, capacidade=1)
            e5.conferir(b, 3, 2, 0.13, capacidade=5)
            eventos_antes = e5.eventos(b)
            estatisticas_antes = e6.consultar(b)
            stack_interrompida = True
            executar('docker', 'compose', 'down')  # nunca -v
            executar('docker', 'compose', 'up', '-d')
            e5.aguardar_api()
            executar(sys.executable, str(ROOT / 'scripts/testar_etapa4.py'))
            assert expect('GET', f"/pedidos/{pa['id']}", 200) == pa
            assert expect('GET', f"/pedidos/{pb['id']}", 200) == pb
            assert e6.consultar(b) == estatisticas_antes and e5.eventos(b) == eventos_antes
            stack_interrompida = False
            print('OK: pedidos, projeção e recibos persistem após down/up sem remoção de volumes', flush=True)
    finally:
        if stack_interrompida:
            executar('docker', 'compose', 'up', '-d')
            e5.aguardar_api()
        if f is not None:
            for s in page('sessoes', filmeId=f)['content']:
                for p in page('pedidos', sessaoId=s['id'])['content']:
                    expect('DELETE', f"/pedidos/{p['id']}", 204)
                expect('DELETE', f"/sessoes/{s['id']}", 204)
            expect('DELETE', f'/filmes/{f}', 204)
        for sala in salas:
            expect('DELETE', f'/salas/{sala}', 204)
        print('Fim da limpeza da etapa 7; registros técnicos são mantidos. Prefixo:', tag, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--recriar', action='store_true', help='recria toda a stack durante o teste de persistência (sem apagar volumes)')
    args = parser.parse_args()
    if not __debug__:
        parser.error('Execute Python sem -O: os asserts precisam estar ativos.')
    if sys.version_info < (3, 10):
        parser.error('Python 3.10 ou superior é necessário.')
    os.chdir(ROOT)
    import testar_etapa3 as e3
    # O módulo legado lê sys.argv[1] como URL; não deixar --recriar virar a URL.
    e3.BASE = 'http://localhost:8080'
    import testar_etapa5 as e5
    import testar_etapa6 as e6
    executar('docker', 'compose', 'config', '--quiet')
    # Confere que o projeto Compose selecionado realmente publica as portas locais usadas pelos testes.
    for servico, porta, host in [('api', '8080', '8080'), ('postgres', '5432', '5437'), ('rabbitmq', '15672', '15672')]:
        endereco = e5.compose('port', servico, porta)
        assert endereco.strip().endswith(':' + host), f'{servico}: porta inesperada {endereco}'
    executar(sys.executable, str(ROOT / 'scripts/testar_etapa4.py'))
    migracoes = e5.sql("SELECT version || ':' || success::text FROM flyway_schema_history WHERE version IS NOT NULL ORDER BY installed_rank")
    assert {'1:true', '2:true', '3:true'} <= set(migracoes.splitlines()), migracoes
    print('OK: migrations V1, V2 e V3 aplicadas', flush=True)
    verificar_contrato(e3)
    for etapa in (3, 5, 6):
        executar(sys.executable, str(ROOT / f'scripts/testar_etapa{etapa}.py'))
    limites(e3, e5, e6, args.recriar)
    print('\nVALIDAÇÃO INTEGRADA N3 APROVADA (etapas 3–7).', flush=True)
    if not args.recriar:
        print('Teste adicional de recriação da stack não executado; use --recriar.', flush=True)


if __name__ == '__main__':
    main()
