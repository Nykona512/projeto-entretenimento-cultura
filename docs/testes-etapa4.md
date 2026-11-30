# Testes da etapa 4 — Infraestrutura RabbitMQ

> Roteiro histórico da etapa 4. A partir da etapa 5, o producer e o consumer estão ativos; consulte [testes da etapa 5](testes-etapa5.md) para o fluxo completo. O número de consumidores da fila principal passa a ser pelo menos um após a inicialização.

Esta etapa não implementa ainda o producer, o consumer ou o Transactional Outbox. Não publica mensagens de negócio e não altera o schema do banco. Os testes abaixo comprovam somente a topologia do broker, a conexão AMQP e a continuidade da API; o aceite da carta secreta exigirá também o fluxo completo na etapa seguinte.

## 1. Inicialização e topologia

Pré-requisitos: Docker Desktop em execução, Compose v2, Python 3.10+ (para os scripts). Encerre uma eventual execução local do Maven para liberar a porta 8080.

```bash
docker compose config
docker compose up --build -d
docker compose ps
python scripts/testar_etapa4.py
```

No Windows, use `py` no lugar de `python`, se necessário. O script espera a API e o RabbitMQ ficarem disponíveis, verifica as cinco rotas de listagem, o OpenAPI, a topologia e a presença de conexão AMQP, sem escrever dados. As credenciais e URLs padrão podem ser sobrescritas pelas variáveis `CINEMA_API_URL`, `CINEMA_RABBITMQ_URL`, `CINEMA_RABBITMQ_USER` e `CINEMA_RABBITMQ_PASSWORD`.

Painel: <http://localhost:15672>, usuário `cinema`, senha `cinema-local` (somente desenvolvimento). Em **Queues and Streams**, devem aparecer duas filas duráveis; em **Exchanges**, as duas exchanges diretas e seus bindings. O número de consumers das filas próprias pode ser zero: ainda não há consumidor de negócio. Não publique mensagens de teste manualmente nessas filas, pois o futuro consumer espera um contrato definido.

| Exchange | Routing key | Fila |
|---|---|---|
| `cinema.eventos` | `sessao.estatisticas.atualizar` | `cinema.sessoes.estatisticas` |
| `cinema.eventos.erros` | `sessao.estatisticas.erro` | `cinema.sessoes.estatisticas.erros` |

A segunda fila é a DLQ (destino de mensagens rejeitadas sem requeue). Ela será usada quando o tratamento de falhas do consumer for implementado. Durabilidade da fila não substitui mensagens persistentes e confirmação de publicação; isso será implementado pelo producer. A infraestrutura local usa um único nó, não um cluster de alta disponibilidade.

```bash
docker compose logs --tail=100 api
docker compose exec rabbitmq rabbitmqctl list_queues name durable consumers messages
docker compose exec rabbitmq rabbitmqctl list_bindings source_name destination_name routing_key
```

## 2. API sem RabbitMQ

Com o projeto em execução e em banco de desenvolvimento:

```bash
docker compose stop rabbitmq
python scripts/testar_etapa4.py --somente-api
python scripts/testar_etapa3.py
```

O primeiro script verifica as consultas e o Swagger; o segundo cria dados temporários e verifica também compras, alterações, exclusões, rollback e concorrência, limpando seus registros ao final. O resultado esperado é que ambos passem mesmo com o broker parado. Confira que `docker compose ps -a` mostra RabbitMQ parado. Para verificar que a API também consegue **iniciar** sem o broker, faça:

```bash
docker compose restart api
python scripts/testar_etapa4.py --somente-api
```

A tarefa de inicialização do RabbitMQ tenta novamente em segundo plano; uma falha pode aparecer nos logs, mas não deve impedir o funcionamento HTTP. A API continua dependendo do PostgreSQL.

## 3. Recuperação

```bash
docker compose start rabbitmq
python scripts/testar_etapa4.py
```

Não reinicie a API nesse passo: o script deve voltar a confirmar a topologia e a conexão. O volume `rabbitmq_data` e o hostname estável preservam o estado do broker entre recriações normais. Para confirmar que o código anterior permanece funcionando também com o broker ligado, execute novamente `python scripts/testar_etapa3.py`.

Não use `docker compose down -v`: apaga ambos os volumes, inclusive os dados do cinema. Se ocorrer falha, preserve os volumes e consulte `docker compose logs --tail=150 api rabbitmq`.

## 4. Resultado esperado

- [ ] Compose sobe API, PostgreSQL e RabbitMQ.
- [ ] Script confirma conexão e topologia real no RabbitMQ.
- [ ] CRUD e regras da etapa 3 continuam funcionando com broker ligado e desligado.
- [ ] API consegue reiniciar enquanto o RabbitMQ está parado.
- [ ] RabbitMQ volta a aceitar conexão sem reiniciar a API.

O teste de eventos de negócio, publicação confirmada, reentrega, persistência do Outbox e atualização de estatísticas será feito após a implementação dessas funcionalidades.
