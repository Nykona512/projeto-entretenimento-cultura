# Carga e robustez — carta secreta C★

O enunciado exige mensageria real, consumer assíncrono e resposta da API mesmo durante atrasos ou falhas do broker. Não estabelece uma meta numérica de throughput. Este roteiro mede o comportamento, sem declarar capacidade máxima ou garantia de SLA.

## Preparação

Use somente a stack local de desenvolvimento, sem outros usuários, outros scripts ou operações simultâneas. O teste para e inicia RabbitMQ e reinicia a API. Não apaga volumes; cria registros temporários com prefixo `N3-carga-`. Python 3.10+ (sem bibliotecas externas); Docker Compose em execução, portas locais padrão. Não use `python -O`, pois as funções auxiliares usam `assert`.

```bash
docker compose up --build -d
python scripts/testar_etapa7.py --recriar
python scripts/testar_carga_n3.py --requisicoes 100 --concorrencia 12 --relatorio carga-n3.json
```

No Windows, `py` pode substituir `python`. Rode primeiro a regressão. O teste de carga aceita 10–5000 requisições por fase, 1–256 workers e `--timeout` de drenagem (300 s por padrão). Aumente gradualmente, por exemplo 200/24 ou 500/32, somente depois de validar os cenários menores. Não execute no ambiente de produção. Não execute várias instâncias do script simultaneamente.

## O que é verificado

| Fase | Padrão (100 POSTs por fase) | Resultado esperado |
|---|---|---|
| Broker ligado | 100 compras de inteira, sala de 50 lugares | 50 HTTP 201 e 50 HTTP 400 de lotação |
| Broker parado | 100 compras de meia, sala de 100 lugares | 40 HTTP 201 e 60 HTTP 400 de cota |
| Broker parado | 100 compras de inteira, mesma sessão | 60 HTTP 201 e 40 HTTP 400 de lotação |
| Restart da API | Broker continua parado | 100 pedidos da sessão e 100 eventos novos pendentes preservados |
| Recuperação | Broker iniciado | Todos os 100 eventos publicados e consumidos; projeção 100/100, 60 inteiras, 40 meias, receita R$ 2.400,00 |
| Duplicata | Reenvio de evento já processado | Mesmo recibo e projeção; log de duplicata |

O script confronta os IDs e valores dos pedidos, a quantidade/tipo de ingressos, a ausência de novos pedidos órfãos, os eventos, os recibos e as estatísticas. Rejeições esperadas são parte da regra de negócio, não falhas de infraestrutura. HTTP 5xx, erro de rede, HTTP inesperado, HTTP 400 com mensagem de negócio diferente da esperada, quantidade incorreta de respostas ou divergência do estado persistido reprovam o teste. Ao detectar falha HTTP/rede ou mensagem inesperada de rejeição, os workers deixam de iniciar novos POSTs; os que já estão em andamento terminam. Não há retry de POST pelo cliente, evitando criar compras adicionais quando uma resposta se perde.

### Teste opcional da DLQ

```bash
python scripts/testar_carga_n3.py --requisicoes 100 --concorrencia 12 --dlq --relatorio carga-n3-dlq.json
```

Injeta uma mensagem com ID existente e sessão incompatível. Espera a fila de erros crescer e confirma que as duas projeções válidas não mudaram e verifica que o consumidor processa um novo cancelamento depois da rejeição. A mensagem inválida fica na DLQ como evidência; não limpe a fila inteira, pois pode conter outras mensagens. O teste pressupõe ausência de outros produtores/consumidores de teste. Eventos e recibos técnicos são mantidos para auditoria, inclusive após a limpeza de pedidos e sessões. Se a limpeza falhar, use o prefixo informado para localizar os registros; não remova volumes.

## Métricas

Cada fase imprime um objeto JSON com duração, requisições/s, distribuição dos códigos HTTP e latência p50/p95/p99/máxima (ms, método nearest-rank). A latência começa quando um worker inicia o POST e termina após receber a resposta; não inclui a espera por worker livre. O throughput inclui sucessos e rejeições esperadas. É uma carga em lote com concorrência limitada, não um teste de soak nem uma garantia de capacidade máxima. O tempo de recuperação inclui `docker compose start rabbitmq`, retomada e drenagem até confirmação dos eventos da sessão. O relatório opcional salva os resultados coletados, inclusive configuração do Outbox no container, requisições executadas e não enviadas, e amostras de diagnóstico se `--monitorar` for informado; use um nome diferente por execução. O teste aguarda publicação e recibos globais antes de iniciar e após a limpeza de uma execução aprovada. Se houver evento válido sem recibo na DLQ, investigue-o antes de repetir. Veja [benchmark e ajustes do Outbox](benchmark-n3.md).

Registre o hardware, recursos do Docker Desktop, data, parâmetros e resultados reais. Compare latências e tempos de recuperação sem inventar metas do professor. Se o timeout for insuficiente, examine o backlog e os logs antes de aumentar o prazo. O lock global, a confirmação individual do producer, o tamanho e intervalo configuráveis dos lotes e o recálculo da projeção limitam o paralelismo. Não aumente threads do consumer indiscriminadamente: o lock ainda serializa as escritas.

## Inspeção durante a demonstração

```bash
docker compose ps
docker compose logs --tail=100 api rabbitmq
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT count(*) FILTER (WHERE publicado_em IS NULL) AS pendentes_publicacao, count(*) FILTER (WHERE publicado_em IS NOT NULL AND p.evento_id IS NULL) AS publicados_sem_recibo FROM evento_outbox o LEFT JOIN evento_processado p ON p.evento_id=o.id;"
```

O painel em `http://localhost:15672` (cinema / cinema-local) mostra a fila, consumidores e DLQ. Uma fila vazia pode indicar consumo rápido, não ausência de mensagens. Com o broker parado, o backlog permanece no PostgreSQL; o relatório não depende de métricas do painel nesse momento.

## Limites da garantia

O padrão Outbox evita que uma compra confirmada dependa da comunicação com RabbitMQ e admite reentregas. A deduplicação protege a projeção, não fornece idempotência de POST HTTP. Não há alta disponibilidade do PostgreSQL/RabbitMQ, garantia de processamento exatamente uma vez, proteção contra remoção de volumes, nem reprocessamento automático de falhas definitivas da DLQ. O teste não simula falha física de disco ou perda total de dados. A carta é demonstrada por evidências reais; a avaliação final cabe ao professor.
