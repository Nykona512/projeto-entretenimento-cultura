"""Verifica API e infraestrutura RabbitMQ sem publicar mensagens nem alterar dados."""
import argparse
import base64
import json
import os
import sys
import time
from urllib.error import HTTPError, URLError
from urllib.request import Request, urlopen

API = os.environ.get("CINEMA_API_URL", "http://127.0.0.1:8080").rstrip("/")
BROKER = os.environ.get("CINEMA_RABBITMQ_URL", "http://127.0.0.1:15672").rstrip("/")
USER = os.environ.get("CINEMA_RABBITMQ_USER", "cinema")
PASSWORD = os.environ.get("CINEMA_RABBITMQ_PASSWORD", "cinema-local")
AUTH = "Basic " + base64.b64encode(f"{USER}:{PASSWORD}".encode()).decode()
EXCHANGE = "cinema.eventos"
EXCHANGE_ERROS = "cinema.eventos.erros"
FILA = "cinema.sessoes.estatisticas"
FILA_ERROS = "cinema.sessoes.estatisticas.erros"
CHAVE = "sessao.estatisticas.atualizar"
CHAVE_ERROS = "sessao.estatisticas.erro"


def obter(url, auth=None):
    headers = {"Accept": "application/json"}
    if auth:
        headers["Authorization"] = auth
    with urlopen(Request(url, headers=headers), timeout=5) as resposta:
        if resposta.status != 200:
            raise RuntimeError(f"HTTP {resposta.status}: {url}")
        return json.load(resposta)


def exigir(condicao, mensagem):
    if not condicao:
        raise RuntimeError(mensagem)


def verificar_api():
    for recurso in ("filmes", "salas", "sessoes", "pedidos", "ingressos"):
        pagina = obter(f"{API}/{recurso}?page=0&size=1")
        exigir(isinstance(pagina.get("content"), list), f"Resposta inválida: /{recurso}")
    contrato = obter(f"{API}/v3/api-docs")
    exigir("/pedidos" in contrato.get("paths", {}), "Contrato OpenAPI incompleto")


def verificar_broker():
    def listar(recurso):
        return obter(f"{BROKER}/api/{recurso}", AUTH)

    exchanges = {e["name"]: e for e in listar("exchanges") if e["vhost"] == "/"}
    filas = {q["name"]: q for q in listar("queues") if q["vhost"] == "/"}
    bindings = listar("bindings")
    for nome in (EXCHANGE, EXCHANGE_ERROS):
        e = exchanges.get(nome, {})
        exigir(e.get("type") == "direct" and e.get("durable") is True
               and e.get("auto_delete") is False, f"Exchange ausente ou incorreta: {nome}")
    for nome in (FILA, FILA_ERROS):
        q = filas.get(nome, {})
        exigir(q.get("durable") is True and q.get("auto_delete") is False
               and q.get("exclusive") is False, f"Fila ausente ou incorreta: {nome}")
    args = filas[FILA].get("arguments", {})
    exigir(args.get("x-dead-letter-exchange") == EXCHANGE_ERROS
           and args.get("x-dead-letter-routing-key") == CHAVE_ERROS,
           "Destino de mensagens rejeitadas incorreto")
    for exchange, fila, chave in ((EXCHANGE, FILA, CHAVE), (EXCHANGE_ERROS, FILA_ERROS, CHAVE_ERROS)):
        exigir(any(b["vhost"] == "/" and b["source"] == exchange
                   and b["destination"] == fila and b["destination_type"] == "queue"
                   and b["routing_key"] == chave for b in bindings), f"Binding ausente: {chave}")
    # Com a API conectada, o cliente AMQP deve aparecer no painel do broker.
    exigir(any(c.get("user") == USER and c.get("vhost") == "/"
               for c in listar("connections")), "Nenhuma conexão AMQP do usuário da aplicação")


def aguardar(verificacao, descricao, limite):
    fim = time.monotonic() + limite
    while True:
        try:
            verificacao()
            print(f"OK: {descricao}")
            return
        except HTTPError as e:
            if e.code in (401, 403):
                raise RuntimeError(f"Credenciais ou permissões inválidas: {e.url}") from e
            erro = e
        except (URLError, OSError, RuntimeError, ValueError, KeyError, AttributeError) as e:
            erro = e
        if time.monotonic() >= fim:
            raise RuntimeError(f"{descricao}: {erro}") from erro
        time.sleep(2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--somente-api", action="store_true", help="usar com RabbitMQ desligado")
    parser.add_argument("--timeout", type=int, default=90, help="limite aproximado por verificação, em segundos")
    args = parser.parse_args()
    if args.timeout < 1:
        parser.error("--timeout deve ser positivo")
    try:
        aguardar(verificar_api, "cinco listagens paginadas e OpenAPI", args.timeout)
        if not args.somente_api:
            aguardar(verificar_broker, "exchanges, filas duráveis, bindings, DLX e conexão AMQP", args.timeout)
        print("Verificações da etapa 4 passaram.")
        return 0
    except RuntimeError as e:
        print(f"FALHA: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
