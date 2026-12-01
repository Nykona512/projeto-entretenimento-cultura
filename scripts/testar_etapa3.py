"""Teste HTTP de regressão da N3. Uso: python scripts/testar_etapa3.py [URL]."""
import json
import os
import sys
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timedelta
from urllib.error import HTTPError
from urllib.parse import urlencode
from urllib.request import Request, urlopen
from uuid import uuid4

BASE = (sys.argv[1] if __name__ == '__main__' and len(sys.argv) > 1
        else os.environ.get('CINEMA_API_URL', 'http://127.0.0.1:8080')).rstrip('/')
TAG = 'N3-teste-' + uuid4().hex[:12]


def http(method, path, body=None):
    data = None if body is None else json.dumps(body).encode()
    req = Request(BASE + path, data=data, method=method, headers={'Content-Type': 'application/json'})
    try:
        with urlopen(req, timeout=30) as res:
            raw = res.read()
            return res.status, json.loads(raw) if raw else None
    except HTTPError as err:
        raw = err.read()
        try:
            result = json.loads(raw)
        except ValueError:
            result = raw.decode(errors='replace')
        return err.code, result


def expect(method, path, code, body=None):
    status, value = http(method, path, body)
    assert status == code, f'{method} {path}: esperado {code}, obtido {status}: {value}'
    if code in (400, 404, 409):
        assert value['status'] == code and 'mensagem' in value and 'campos' in value, value
    return value


def page(resource, **filters):
    return expect('GET', '/' + resource + '?' + urlencode({'size': 200, **filters}), 200)


def pedido(sessao, *tipos):
    return {'sessaoId': sessao, 'ingressos': [{'tipo': t} for t in tipos]}


def check(condition, label):
    assert condition, label
    print('OK:', label)


def main():
    f = r = None
    try:
        f = expect('POST', '/filmes', 201, {'titulo': TAG, 'duracaoMinutos': 90})['id']
        r = expect('POST', '/salas', 201, {'nome': TAG, 'capacidade': 5})['id']
        expect('PUT', f'/filmes/{f}', 200, {'titulo': TAG + ' editado', 'duracaoMinutos': 90})
        expect('PUT', f'/salas/{r}', 200, {'nome': TAG + ' editada', 'capacidade': 5})
        pg = page('filmes', titulo=TAG.upper(), size=1, sort='titulo,desc')
        check(pg['totalElements'] == 1 and pg['content'][0]['id'] == f and pg['number'] == 0 and pg['size'] == 1, 'paginação e filtro textual')
        check(page('salas', nome=TAG, capacidade=5)['totalElements'] == 1, 'filtros combinados')
        expect('GET', '/filmes?sort=inexistente,asc', 400)
        expect('GET', '/ingressos?tipo=INVALIDO', 400)
        start = datetime.now().replace(microsecond=0) + timedelta(days=30)
        sess = {'filmeId': f, 'salaId': r, 'inicio': start.isoformat(), 'precoInteira': 30}
        a = expect('POST', '/sessoes', 201, sess)['id']
        expect('POST', '/sessoes', 400, {**sess, 'inicio': (start + timedelta(minutes=109)).isoformat()})
        other = {**sess, 'inicio': (start + timedelta(minutes=110)).isoformat()}
        b = expect('POST', '/sessoes', 201, other)['id']
        expect('PUT', f'/sessoes/{b}', 400, sess)
        expect('PUT', f'/sessoes/{b}', 200, {**other, 'precoInteira': 32})
        pg = page('sessoes', salaId=r, filmeId=f, sort='inicio,desc', size=1)
        check(pg['totalElements'] == 2 and pg['totalPages'] == 2 and pg['content'][0]['id'] == b, 'R2, paginação e ordenação de sessões')
        expect('DELETE', f'/filmes/{f}', 409)
        expect('DELETE', f'/salas/{r}', 409)
        expect('PUT', f'/filmes/{f}', 409, {'titulo': TAG, 'duracaoMinutos': 100})
        expect('PUT', f'/salas/{r}', 409, {'nome': TAG, 'capacidade': 6})
        expect('POST', '/pedidos', 400, pedido(a, *(['INTEIRA'] * 7)))
        p = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA', 'MEIA'))
        q = expect('POST', '/pedidos', 201, pedido(a, 'MEIA'))
        pid, qid = p['id'], q['id']
        inteira, meia = [i['id'] for i in p['ingressos']]
        check(p['valorTotal'] == 45 and page('pedidos', sessaoId=a)['totalElements'] == 2, 'total e filtro de pedidos sem duplicação')
        expect('POST', '/ingressos', 400, {'pedidoId': pid, 'tipo': 'MEIA'})
        expect('PUT', f'/ingressos/{inteira}', 400, {'tipo': 'MEIA'})
        expect('DELETE', f'/sessoes/{a}', 409)
        expect('PUT', f'/sessoes/{a}', 409, {**sess, 'precoInteira': 31})
        novo = expect('POST', '/ingressos', 201, {'pedidoId': pid, 'tipo': 'INTEIRA'})['id']
        expect('PUT', f'/ingressos/{meia}', 200, {'tipo': 'INTEIRA'})
        expect('PUT', f'/ingressos/{inteira}', 200, {'tipo': 'MEIA'})
        check(expect('GET', f'/pedidos/{pid}', 200)['valorTotal'] == 75, 'edição de tipo recalcula o total')
        check(page('ingressos', sessaoId=a, pedidoId=pid, tipo='MEIA')['totalElements'] == 1, 'filtros de ingresso')
        expect('DELETE', f'/ingressos/{novo}', 204)
        expect('GET', f'/ingressos/{novo}', 404)
        expect('DELETE', f"/ingressos/{q['ingressos'][0]['id']}", 409)
        antes = expect('GET', f'/pedidos/{pid}', 200)
        expect('PUT', f'/pedidos/{pid}', 400, pedido(a, 'MEIA', 'MEIA', 'MEIA'))
        check(expect('GET', f'/pedidos/{pid}', 200) == antes, 'rollback mantém IDs e valor do pedido original')
        atualizado = expect('PUT', f'/pedidos/{pid}', 200, pedido(b, 'INTEIRA', 'MEIA'))
        check(atualizado['id'] == pid and atualizado['valorTotal'] == 48 and all(i['sessaoId'] == b for i in atualizado['ingressos']), 'atualização atômica do pedido para outra sessão')
        expect('DELETE', f'/pedidos/{pid}', 204)
        expect('GET', f'/pedidos/{pid}', 404)
        expect('DELETE', f'/pedidos/{qid}', 204)
        # Sala com 5 lugares: duas compras simultâneas de 3 não podem passar juntas.
        with ThreadPoolExecutor(max_workers=2) as pool:
            res = list(pool.map(lambda _: http('POST', '/pedidos', pedido(a, 'INTEIRA', 'INTEIRA', 'INTEIRA')), range(2)))
        check(sorted(status for status, _ in res) == [201, 400], 'concorrência respeita a lotação')
        check(page('ingressos', sessaoId=a)['totalElements'] == 3, 'compra rejeitada não deixa ingressos parciais')
        # R3 também vale quando os ingressos são incluídos individualmente.
        c = expect('POST', '/salas', 201, {'nome': TAG + ' grande', 'capacidade': 10})['id']
        d = expect('POST', '/sessoes', 201, {**sess, 'salaId': c})['id']
        seis = expect('POST', '/pedidos', 201, pedido(d, *(['INTEIRA'] * 6)))['id']
        expect('POST', '/ingressos', 400, {'pedidoId': seis, 'tipo': 'INTEIRA'})
        check(page('ingressos', pedidoId=seis)['totalElements'] == 6, 'R3 também na emissão individual')
        print('Todos os testes funcionais passaram. Limpando dados de teste...')
    finally:
        # Apenas registros ligados ao filme e às salas de nome exclusivo criados por esta execução.
        # Não apaga volumes nem registros de outros testes.
        if f is not None:
            for s in page('sessoes', filmeId=f)['content']:
                for p in page('pedidos', sessaoId=s['id'])['content']:
                    expect('DELETE', f"/pedidos/{p['id']}", 204)
                expect('DELETE', f"/sessoes/{s['id']}", 204)
            expect('DELETE', f'/filmes/{f}', 204)
        if r is not None:
            for sala in page('salas', nome=TAG)['content']:
                expect('DELETE', f"/salas/{sala['id']}", 204)
        print('Fim da limpeza (se houve falha, confira registros com o prefixo', TAG + ').')


if __name__ == '__main__':
    main()
