"""Testa a API de estatísticas e a consistência eventual. Python 3.10+, sem pip.
ATENÇÃO: interrompe e restabelece RabbitMQ; execute somente no Compose de desenvolvimento.
"""
from datetime import datetime, timedelta
from decimal import Decimal
from uuid import uuid4

from testar_etapa3 import expect, pedido, page
from testar_etapa5 import aguardar, aguardar_api, compose, eventos

TAG = 'N3-estatisticas-' + uuid4().hex[:12]
CAMPOS = ('capacidade', 'ingressosVendidos', 'ingressosInteira', 'ingressosMeia',
          'ingressosDisponiveis', 'percentualOcupacao', 'receitaTotal', 'atualizadoEm')


def consultar(sessao):
    d = expect('GET', f'/sessoes/{sessao}/estatisticas', 200)
    assert d['sessaoId'] == sessao and d['status'] in ('ATUALIZADA', 'DESATUALIZADA', 'PENDENTE'), d
    assert all(k in d for k in CAMPOS), d
    return d


def conferir(sessao, capacidade, inteiras, meias, percentual, receita):
    def pronto():
        d = consultar(sessao)
        if d['status'] != 'ATUALIZADA':
            return False
        assert (d['capacidade'], d['ingressosVendidos'], d['ingressosInteira'],
                d['ingressosMeia'], d['ingressosDisponiveis']) == (
                    capacidade, inteiras + meias, inteiras, meias, capacidade - inteiras - meias), d
        assert Decimal(str(d['percentualOcupacao'])) == Decimal(percentual), d
        assert Decimal(str(d['receitaTotal'])) == Decimal(receita), d
        assert d['atualizadoEm'], d
        datetime.fromisoformat(d['atualizadoEm'].replace('Z', '+00:00'))
        return d
    return aguardar(f'estatísticas atualizadas da sessão {sessao}', pronto)


def main():
    f = r = r2 = None
    broker_parado = False
    try:
        aguardar_api()
        api = expect('GET', '/v3/api-docs', 200)
        assert 'get' in api['paths']['/sessoes/{id}/estatisticas']
        expect('GET', '/sessoes/0/estatisticas', 404)
        expect('GET', '/sessoes/invalido/estatisticas', 400)
        print('OK: OpenAPI, sessão inexistente e parâmetro inválido')

        f = expect('POST', '/filmes', 201, {'titulo': TAG, 'duracaoMinutos': 90})['id']
        r = expect('POST', '/salas', 201, {'nome': TAG, 'capacidade': 7})['id']
        r2 = expect('POST', '/salas', 201, {'nome': TAG + '-2', 'capacidade': 10})['id']
        inicio = datetime.now().replace(microsecond=0) + timedelta(days=30)
        dados = {'filmeId': f, 'salaId': r, 'inicio': inicio.isoformat(), 'precoInteira': 30}
        a = expect('POST', '/sessoes', 201, dados)['id']
        conferir(a, 7, 0, 0, '0', '0')
        print('OK: sessão processada sem vendas tem valores zero reais')
        p = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA', 'MEIA'))
        pid = p['id']
        conferir(a, 7, 1, 1, '28.57', '45')
        print('OK: compra, receita e percentual arredondado')
        expect('PUT', f'/pedidos/{pid}', 400, pedido(a, 'MEIA', 'MEIA', 'MEIA'))
        conferir(a, 7, 1, 1, '28.57', '45')
        print('OK: rejeição não modifica estatísticas')
        expect('DELETE', f'/pedidos/{pid}', 204)
        anterior = conferir(a, 7, 0, 0, '0', '0')
        print('OK: cancelamento atualiza ocupação e receita')

        # Sem broker, duas situações distintas: projeção anterior e ausência total.
        broker_parado = True
        compose('stop', 'rabbitmq')
        p2 = expect('POST', '/pedidos', 201, pedido(a, 'INTEIRA', 'INTEIRA'))
        desatualizada = consultar(a)
        assert desatualizada['status'] == 'DESATUALIZADA', desatualizada
        assert all(desatualizada[k] == anterior[k] for k in CAMPOS), desatualizada
        assert any(e['processado_em'] is None for e in eventos(a))
        b_dados = {**dados, 'inicio': (inicio + timedelta(hours=3)).isoformat()}
        b = expect('POST', '/sessoes', 201, b_dados)['id']
        pendente = consultar(b)
        assert pendente['status'] == 'PENDENTE' and all(pendente[k] is None for k in CAMPOS), pendente
        print('OK: broker desligado — projeção antiga e primeira projeção pendente')
        compose('start', 'rabbitmq')
        broker_parado = False
        conferir(a, 7, 2, 0, '28.57', '60')
        conferir(b, 7, 0, 0, '0', '0')
        print('OK: recuperação automática das duas projeções')

        # Alterar a sala de uma sessão sem ingressos também altera a projeção.
        expect('PUT', f'/sessoes/{b}', 200, {**b_dados, 'salaId': r2})
        conferir(b, 10, 0, 0, '0', '0')
        expect('PUT', f"/pedidos/{p2['id']}", 200, pedido(b, 'INTEIRA', 'MEIA'))
        conferir(a, 7, 0, 0, '0', '0')
        conferir(b, 10, 1, 1, '20', '45')
        print('OK: mudança de capacidade e transferência de pedido')
        expect('DELETE', f"/pedidos/{p2['id']}", 204)
        conferir(b, 10, 0, 0, '0', '0')
        expect('DELETE', f'/sessoes/{b}', 204)
        expect('GET', f'/sessoes/{b}/estatisticas', 404)
        print('OK: sessão excluída não possui estatísticas acessíveis')
        print('Todos os testes da etapa 6 passaram. Limpando dados de teste...')
    finally:
        if broker_parado:
            compose('start', 'rabbitmq')
        if f is not None:
            for s in page('sessoes', filmeId=f)['content']:
                for p in page('pedidos', sessaoId=s['id'])['content']:
                    expect('DELETE', f"/pedidos/{p['id']}", 204)
                expect('DELETE', f"/sessoes/{s['id']}", 204)
            expect('DELETE', f'/filmes/{f}', 204)
        for sala in (r, r2):
            if sala is not None:
                expect('DELETE', f'/salas/{sala}', 204)
        print('Fim da limpeza. Eventos/recibos técnicos são preservados para auditoria.')


if __name__ == '__main__':
    main()
