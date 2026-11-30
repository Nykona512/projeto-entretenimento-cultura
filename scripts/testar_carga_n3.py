"""Carga concorrente e recuperação do Outbox. Execute somente no Compose local.
Python 3.10+, sem dependências externas. Não execute junto de outros testes.
"""
import argparse
import json
import math
import os
import time
from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta
from pathlib import Path
from uuid import uuid4

# Este teste controla o Compose local: nunca envie requisições a outro ambiente.
os.environ['CINEMA_API_URL'] = 'http://127.0.0.1:8080'
os.environ['CINEMA_RABBITMQ_URL'] = 'http://127.0.0.1:15672'
os.environ['CINEMA_RABBITMQ_USER'] = 'cinema'
os.environ['CINEMA_RABBITMQ_PASSWORD'] = 'cinema-local'

from testar_etapa3 import expect, http, page, pedido
from testar_etapa4 import AUTH, BROKER, FILA_ERROS, obter
from testar_etapa5 import (aguardar, aguardar_api, compose, conferir, eventos,
                           sql, publicar_duplicado)


ROOT = Path(__file__).resolve().parents[1]


def exigir(condicao, mensagem):
    if not condicao:
        raise AssertionError(mensagem)


def percentil(valores, p):
    ordenados = sorted(valores)
    return ordenados[max(0, math.ceil(len(ordenados) * p / 100) - 1)]


def rodada(sessao, tipo, quantidade, workers, aceitos, nome, relatorio):
    def comprar(_):
        inicio = time.perf_counter()
        try:
            codigo, dados = http('POST', '/pedidos', pedido(sessao, tipo))
            return codigo, dados, (time.perf_counter() - inicio) * 1000
        except Exception as exc:
            # Sem retry de POST: o servidor pode ter gravado antes da falha de rede.
            return 'ERRO_REDE', str(exc), (time.perf_counter() - inicio) * 1000

    inicio = time.perf_counter()
    with ThreadPoolExecutor(max_workers=workers) as pool:
        resultados = list(pool.map(comprar, range(quantidade)))
    duracao = time.perf_counter() - inicio
    codigos = Counter(str(r[0]) for r in resultados)
    latencias = [r[2] for r in resultados]
    metricas = {
        'fase': nome, 'requisicoes': quantidade, 'concorrencia': workers,
        'http': dict(codigos), 'duracao_s': round(duracao, 3),
        'req_s': round(quantidade / duracao, 2),
        'p50_ms': round(percentil(latencias, 50), 2),
        'p95_ms': round(percentil(latencias, 95), 2),
        'p99_ms': round(percentil(latencias, 99), 2),
        'max_ms': round(max(latencias), 2),
    }
    relatorio.append(metricas)
    print(json.dumps(metricas, ensure_ascii=False), flush=True)
    exigir(codigos['201'] == aceitos and codigos['400'] == quantidade - aceitos,
           f'{nome}: HTTP inesperados: {codigos}; exemplos de falha: '
           f'{[r[:2] for r in resultados if r[0] not in (201, 400)][:3]}')
    ids = [r[1]['id'] for r in resultados if r[0] == 201]
    exigir(len(set(ids)) == aceitos, 'Pedidos duplicados nas respostas')
    preco = 30 if tipo == 'INTEIRA' else 15
    for codigo, dados, _ in resultados:
        if codigo == 201:
            exigir(dados['valorTotal'] == preco and len(dados['ingressos']) == 1
                   and dados['ingressos'][0]['tipo'] == tipo
                   and dados['ingressos'][0]['sessaoId'] == sessao,
                   f'Resposta de compra inconsistente: {dados}')
        else:
            exigir(dados['status'] == 400, f'Erro de domínio inesperado: {dados}')
    return metricas, ids


def conferir_banco(sessao, inteiras, meias, ids):
    dados = json.loads(sql(f'''SELECT json_build_object(
        'inteiras', count(*) FILTER (WHERE i.tipo='INTEIRA'),
        'meias', count(*) FILTER (WHERE i.tipo='MEIA'),
        'receita', coalesce(sum(i.valor),0),
        'total_pedidos', coalesce(sum(p.valor_total),0),
        'pedidos', coalesce(json_agg(p.id ORDER BY p.id), '[]'::json))
        FROM ingresso i JOIN pedido p ON p.id=i.pedido_id WHERE i.sessao_id={int(sessao)}'''))
    receita = 30 * inteiras + 15 * meias
    exigir(dados == {'inteiras': inteiras, 'meias': meias, 'receita': receita,
                     'total_pedidos': receita, 'pedidos': sorted(ids)}, f'Banco inconsistente: {dados}')


def conferir_projecao(sessao, capacidade, inteiras, meias, timeout):
    total = inteiras + meias

    def pronto():
        dados = expect('GET', f'/sessoes/{sessao}/estatisticas', 200)
        if dados['status'] != 'ATUALIZADA':
            return False
        exigir((dados['capacidade'], dados['ingressosVendidos'], dados['ingressosInteira'],
                dados['ingressosMeia'], dados['ingressosDisponiveis'], dados['receitaTotal']) ==
               (capacidade, total, inteiras, meias, capacidade - total, inteiras * 30 + meias * 15), dados)
        ev = eventos(sessao)
        exigir(len(ev) == total + 1, f'Quantidade incorreta de eventos: {len(ev)}')
        return dados if all(e['publicado_em'] and e['processado_em'] for e in ev) else False

    return aguardar('projeção e recibos da sessão ' + str(sessao), pronto, timeout=timeout)


def fila_erros():
    return obter(f'{BROKER}/api/queues/%2F/{FILA_ERROS}', AUTH)['messages']


def limpar(sessao):
    # Sempre consulta a primeira página após excluir; não deixa dados >200 registros.
    while True:
        pedidos = page('pedidos', sessaoId=sessao)['content']
        if not pedidos:
            break
        for p in pedidos:
            expect('DELETE', f"/pedidos/{p['id']}", 204)
    expect('DELETE', f'/sessoes/{sessao}', 204)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--requisicoes', type=int, default=100, help='POSTs por fase (10 a 1000)')
    parser.add_argument('--concorrencia', type=int, default=12, help='Workers HTTP (1 a 64)')
    parser.add_argument('--timeout', type=int, default=300, help='Prazo de drenagem em segundos')
    parser.add_argument('--dlq', action='store_true', help='Injeta um evento inválido e deixa evidência na DLQ')
    parser.add_argument('--relatorio', type=Path, help='Salva métricas JSON em caminho local')
    args = parser.parse_args()
    if not 10 <= args.requisicoes <= 1000 or not 1 <= args.concorrencia <= 64 or args.timeout < 30:
        parser.error('Use 10–1000 requisições, 1–64 workers e timeout >= 30.')
    os.chdir(ROOT)
    for servico, porta, host in [('api', '8080', '8080'), ('rabbitmq', '15672', '15672'),
                                 ('postgres', '5432', '5437')]:
        exigir(compose('port', servico, porta).endswith(':' + host), 'Compose local incompatível')
    n, workers, timeout = args.requisicoes, args.concorrencia, args.timeout
    tag = 'N3-carga-' + uuid4().hex[:12]
    filme = None
    salas, sessoes, metricas = [], [], []
    broker_parado = False
    resultado = {'status': 'FALHOU', 'tag': tag, 'fases': metricas, 'inicio': datetime.now().isoformat()}
    try:
        aguardar_api()
        aguardar('fila de erros disponível', lambda: fila_erros() >= 0, timeout=timeout)
        filme = expect('POST', '/filmes', 201, {'titulo': tag, 'duracaoMinutos': 90})['id']
        for capacidade in (n // 2, n):
            sala = expect('POST', '/salas', 201, {'nome': f'{tag}-{capacidade}', 'capacidade': capacidade})['id']
            salas.append(sala)
            sessao = expect('POST', '/sessoes', 201, {'filmeId': filme, 'salaId': sala,
                'inicio': (datetime.now() + timedelta(days=30)).replace(microsecond=0).isoformat(),
                'precoInteira': 30})['id']
            sessoes.append(sessao)
            conferir_projecao(sessao, capacidade, 0, 0, timeout)
        a, b = sessoes
        orfaos_antes = sql('SELECT count(*) FROM pedido p WHERE NOT EXISTS (SELECT 1 FROM ingresso i WHERE i.pedido_id=p.id)')
        _, ids = rodada(a, 'INTEIRA', n, workers, n // 2, 'broker ligado — disputa da lotação', metricas)
        conferir_banco(a, n // 2, 0, ids)
        conferir_projecao(a, n // 2, n // 2, 0, timeout)
        print('OK: concorrência, lotação e eventos com broker ligado', flush=True)

        broker_parado = True
        compose('stop', 'rabbitmq')
        cota = n * 40 // 100
        _, meias = rodada(b, 'MEIA', n, workers, cota, 'broker desligado — disputa da cota', metricas)
        _, inteiras = rodada(b, 'INTEIRA', n, workers, n - cota, 'broker desligado — completar lotação', metricas)
        conferir_banco(b, n - cota, cota, meias + inteiras)
        exigir(sql('SELECT count(*) FROM pedido p WHERE NOT EXISTS (SELECT 1 FROM ingresso i WHERE i.pedido_id=p.id)') == orfaos_antes,
               'Compras rejeitadas deixaram pedidos órfãos')
        ev = eventos(b)
        exigir(len(ev) == n + 1 and sum(e['publicado_em'] is None and e['processado_em'] is None for e in ev) == n,
               'Eventos pendentes não correspondem às compras confirmadas')
        dados = expect('GET', f'/sessoes/{b}/estatisticas', 200)
        exigir(dados['status'] == 'DESATUALIZADA' and dados['ingressosVendidos'] == 0, dados)
        compose('restart', 'api')
        aguardar_api()
        conferir_banco(b, n - cota, cota, meias + inteiras)
        exigir(sum(e['publicado_em'] is None for e in eventos(b)) == n, 'Eventos não sobreviveram ao restart')
        print(f'OK: {n} compras e eventos persistidos durante falha e reinício da API', flush=True)
        inicio = time.perf_counter()
        compose('start', 'rabbitmq')
        broker_parado = False
        snapshot = conferir_projecao(b, n, n - cota, cota, timeout)
        resultado['recuperacao_s'] = round(time.perf_counter() - inicio, 3)
        resultado['eventos_recuperados'] = n
        print(f"OK: {n} eventos recuperados em {resultado['recuperacao_s']} s", flush=True)

        e = eventos(b)[-1]
        publicar_duplicado(e['id'], b)
        aguardar('reentrega ignorada', lambda: f"Consumer: evento {e['id']} duplicado ignorado." in
                 compose('logs', '--no-color', 'api'), timeout=timeout)
        exigir(expect('GET', f'/sessoes/{b}/estatisticas', 200) == snapshot, 'Duplicata alterou projeção')
        exigir(eventos(b)[-1]['processado_em'] == e['processado_em'], 'Duplicata alterou recibo')
        print('OK: reentrega idempotente após pico de carga', flush=True)
        if args.dlq:
            antes = fila_erros()
            snapshot_a = expect('GET', f'/sessoes/{a}/estatisticas', 200)
            # ID válido, mas sessão incompatível: o consumer deve rejeitar, sem recibo adicional.
            publicar_duplicado(e['id'], a)
            aguardar('mensagem rejeitada na DLQ', lambda: fila_erros() > antes, timeout=timeout)
            exigir(expect('GET', f'/sessoes/{b}/estatisticas', 200) == snapshot, 'Evento inválido alterou projeção')
            exigir(expect('GET', f'/sessoes/{a}/estatisticas', 200) == snapshot_a, 'Evento inválido alterou sessão de destino')
            # Um novo evento válido precisa ser consumido após a rejeição.
            expect('DELETE', f'/pedidos/{inteiras[0]}', 204)
            # Helper histórico confirma todos os recibos, inclusive os anteriores ao cancelamento.
            conferir(b, n - cota - 1, cota, 30 * (n - cota - 1) + 15 * cota, capacidade=n)
            resultado['dlq'] = 'validada; mensagem de teste preservada; consumidor ativo'
            print('OK: evento inconsistente rejeitado e encaminhado à DLQ', flush=True)
        resultado['status'] = 'APROVADO'
    finally:
        try:
            if broker_parado:
                compose('start', 'rabbitmq')
            aguardar_api()
            for sessao in sessoes:
                limpar(sessao)
            if filme is not None:
                expect('DELETE', f'/filmes/{filme}', 204)
            for sala in salas:
                expect('DELETE', f'/salas/{sala}', 204)
        except Exception:
            resultado['status'] = 'FALHOU'
            print(f'Limpeza incompleta. Confira registros com prefixo {tag}.', flush=True)
            raise
        finally:
            if args.relatorio:
                args.relatorio.write_text(json.dumps(resultado, indent=2, ensure_ascii=False) + '\n', encoding='utf-8')
    print('CARGA E RECUPERAÇÃO N3 APROVADAS. Eventos técnicos preservados.', flush=True)


if __name__ == '__main__':
    main()
