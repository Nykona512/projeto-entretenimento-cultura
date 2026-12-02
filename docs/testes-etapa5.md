# Validação da etapa 5 — Carta secreta

## Preparação

Use apenas um ambiente de desenvolvimento. O teste automatizado **para o RabbitMQ e reinicia a API**; outras requisições podem ser interrompidas durante o teste de restart. Ele não apaga volumes. É necessário Docker Compose v2 e Python 3.10+; nenhuma biblioteca Python extra.

Na raiz do repositório:

```sh
docker compose up --build -d
docker compose ps
docker compose logs -f api
```

Aguarde `Started Application` e a topologia do RabbitMQ. O Flyway aplica as migrations V1, V2 e V3 conforme o histórico do banco. A API oferece 25 operações CRUD e `GET /sessoes/{id}/estatisticas`, totalizando 26 operações REST.

## Testes automatizados

Em outro terminal:

```sh
python scripts/testar_etapa3.py
python scripts/testar_etapa4.py
python scripts/testar_etapa5.py
```

No Windows, substitua `python` por `py` se necessário. O teste da etapa 5 pressupõe os nomes de serviços, portas e credenciais locais do Compose original. Execute sem argumentos.

O script cria registros exclusivos, verifica as tabelas técnicas por `docker compose exec -T postgres psql`, e usa o HTTP administrativo do RabbitMQ apenas para simular uma reentrega. As mensagens normais são publicadas pelo producer via AMQP. O script aguarda a consistência eventual, não exige que a projeção seja atualizada no mesmo instante da resposta HTTP.

Casos verificados:

- Criação das sessões, publicação confirmada e recibo persistido.
- Compra válida, agregação correta de quantidade, tipo, capacidade e receita.
- Rollback de edição inválida sem criar evento nem alterar o pedido.
- Inclusão, alteração e exclusão individual de ingresso; mudança de sessão e cancelamento de pedido.
- Compra HTTP 201 com RabbitMQ parado: pedido persistido, evento pendente, projeção desatualizada e falha de publicação registrada.
- Reinicialização da API ainda sem broker, preservando pedido e evento; recuperação automática após ligar o broker.
- Reentrega real da mesma mensagem, comprovada pelo log e pela preservação do recibo e da projeção.
- Remoção da projeção ao excluir a sessão, inclusive com evento atrasado após exclusão.

O teste tenta reativar o RabbitMQ e limpar os registros de negócio no `finally`. Se for interrompido ou a limpeza falhar, execute `docker compose start rabbitmq` e verifique os registros com prefixo `N3-mensageria-`. Os eventos e recibos técnicos são intencionalmente preservados. Não use `docker compose down -v`.

## Inspeção manual

```sh
docker compose logs --tail=100 api
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT id,sessao_id,publicado_em,tentativas,ultimo_erro FROM evento_outbox ORDER BY id DESC LIMIT 10;"
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT * FROM evento_processado ORDER BY evento_id DESC LIMIT 10;"
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT * FROM sessao_estatisticas ORDER BY sessao_id;"
```

No painel `http://localhost:15672` (cinema / cinema-local), abra `Queues and Streams`. A fila `cinema.sessoes.estatisticas` deve mostrar um consumidor ativo após a recuperação. Uma fila vazia pode representar processamento rápido, não ausência de publicação. Os logs do producer e do consumer, junto aos registros do Outbox e recibos, permitem comprovar o fluxo.

## Decisões e limitações

- `Outbox.registrar` exige uma transação já ativa (`MANDATORY`). O `JdbcTemplate` usa a mesma fonte de dados da transação JPA do domínio. A requisição não chama o RabbitMQ.
- O producer agendado busca até o limite configurado de eventos elegíveis (padrão atual 100; intervalo padrão de 500 ms após cada lote), espera até cinco segundos pelo confirm (além dos tempos de conexão e envio), e usa `mandatory` + returns para detectar mensagens sem rota. Falhas permanecem pendentes, com nova tentativa após pelo menos dez segundos. O tempo de tentativa não faz parte da resposta HTTP.
- O ACK do publisher confirma aceitação/roteamento pelo broker, não processamento pelo consumer; `evento_processado` comprova este último.
- O consumer usa o ID persistido para deduplicar; a atualização e o recibo fazem commit juntos. A atualização usa o estado atual do banco, não incrementos de contadores. Se a sessão tiver sido excluída, o evento é reconhecido sem recriar a sessão.
- Mensagens inválidas ou falhas persistentes podem ir para a DLQ após tentativas limitadas (até cinco). A DLQ não é reprocessada automaticamente. Para recuperar um evento válido após corrigir a causa, publique seu JSON original novamente pela exchange `cinema.eventos` e chave `sessao.estatisticas.atualizar` (por exemplo, via painel de desenvolvimento). Não republique mensagens inválidas sem correção. O recibo protege contra duplicação.
- Entrega pelo menos uma vez sob falhas recuperáveis e preservação dos volumes; não há promessa de entrega exatamente uma vez ou tolerância à perda física do banco ou broker de nó único. O Outbox não possui limpeza automática. Não é um projeto de alta disponibilidade.
- A projeção compartilha o lock transacional existente para manter a consistência com escritas de negócio. Isso reduz o paralelismo em troca de simplicidade. Consultas comuns não usam esse lock. A consistência das regras R1, R2 e R3 continua dependendo do banco de dados, não da projeção.
