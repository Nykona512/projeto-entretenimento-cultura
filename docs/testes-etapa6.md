# Testes — Etapa 6: aplicação prática

A rota `GET /sessoes/{id}/estatisticas` torna observável o processamento assíncrono da carta secreta. Não há migrations nem novas dependências nesta etapa. A importação de `MessageListenerContainer` corrigida após o teste da etapa 5 está incorporada.

## Preparação e regressão

Na raiz do repositório, com Docker Desktop/Compose em execução:

```bash
docker compose up --build -d
docker compose ps
```

Aguarde a API responder em `http://localhost:8080/swagger-ui.html`. Execute, sequencialmente:

```bash
python scripts/testar_etapa3.py
python scripts/testar_etapa4.py
python scripts/testar_etapa5.py
python scripts/testar_etapa6.py
```

No Windows, use `py` se necessário. Python 3.10+ e biblioteca padrão. Os scripts 5 e 6 param e iniciam o broker; o 5 também reinicia a API. Use apenas ambiente local de desenvolvimento, sem execução simultânea dos scripts. Não use `docker compose down -v`: remove os volumes persistentes.

## O que o teste 6 verifica

1. Nova rota no OpenAPI, 404 para sessão inexistente e 400 para ID não numérico.
2. Sessão sem vendas processada (zero real), compra com inteira e meia, receita e percentual arredondado (2/7 = 28,57%).
3. Compra inválida não altera estatísticas; cancelamento reduz vendas a zero.
4. Broker desligado: compra continua retornando 201; projeção anterior retorna 200 com `DESATUALIZADA` e mesmos valores/data; nova sessão retorna 200 com `PENDENTE` e campos de métricas nulos.
5. Após recuperar RabbitMQ, aguarda `ATUALIZADA` e confere valores reais, inclusive sessão criada sem broker.
6. Mudança da sala sem ingressos, transferência de pedido entre sessões e exclusão com 404 posterior.

O script cria registros identificados por `N3-estatisticas-`, aguarda por polling (até 120 s por verificação), tenta limpar os dados de negócio no `finally` e restabelecer o broker caso o teste seja interrompido por erro. Eventos e recibos são preservados para auditoria. Se o terminal for encerrado abruptamente ou a limpeza falhar, pode ser necessário executar `docker compose start rabbitmq` e remover os registros de teste pelas rotas REST.

## Demonstração manual (Swagger)

1. Cadastre um filme, uma sala de capacidade 7 e uma sessão futura, preço inteira 30. Anote o ID da sessão.
2. Execute `GET /sessoes/{id}/estatisticas` até retornar `ATUALIZADA`, sem vendas.
3. Compre uma inteira e uma meia pela rota `POST /pedidos`: após processamento, confira 2 vendidos, 5 disponíveis, 28,57% de ocupação e receita 45.
4. Execute `docker compose stop rabbitmq`. Compre mais uma inteira. A compra deve retornar 201 e a consulta deve mostrar `DESATUALIZADA` com os números anteriores.
5. Execute `docker compose start rabbitmq`. Consulte novamente até retornar `ATUALIZADA`, com 3 vendidos, 4 disponíveis, 42,86% e receita 75.
6. Cancele os pedidos e remova a sessão, sala e filme de demonstração se não forem mais necessários.

O status não representa saúde do broker: indica existência da projeção e ausência/presença de eventos sem recibo no snapshot consultado. A publicação agendada, as tentativas e a recuperação podem atrasar a atualização. Não confundir consistência eventual com disponibilidade transacional para venda.
