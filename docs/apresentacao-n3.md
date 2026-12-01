# Etapa 9 — Roteiro da apresentação N3

Sistema de Ingressos de Cinema | SATC — Backend | C5 Arca + C★ Mensageiro Interestelar.

Referência: [enunciado oficial, seção 7](https://github.com/placidodaniel/backend-aulas-satc/blob/main/Projeto%20Final/projeto-final.md#7-apresentação). A janela prevista é 5 min de organização, 15 min de apresentação e 5 min de perguntas, ajustável pelo professor. Todos os três integrantes devem estar presentes. O roteiro usa demonstração ao vivo por PowerShell/HTTP e Swagger; slides não são obrigatórios. Os papéis abaixo são **sugestões de fala**, não afirmações sobre quem implementou cada parte. Cada integrante deve informar sua contribuição real.

## 1. Distribuição dos 15 minutos

| Tempo | Apresentador sugerido | Conteúdo / evidência |
|---|---|---|
| 0:00–1:00 | João Victor | Apresentar os três integrantes e contribuições reais; tema Entretenimento e Cultura |
| 1:00–3:00 | João Victor | Problema do cinema; cinco entidades, relacionamentos, R1–R3; processamento em tempo real (consistência eventual) |
| 3:00–5:00 | Victor Valentim Brignoli | Controller → Service → Repository; Dockerfile e Compose; `docker compose ps`, Swagger |
| 5:00–7:00 | Victor Valentim Brignoli | Demonstração CRUD, paginação/filtro e rejeições R1, R2, R3 |
| 7:00–9:00 | Lucas Raupp Ferreira | C★: compra e Outbox atômicos, producer, broker, consumer, projeção; confirms, recibos |
| 9:00–12:00 | Lucas Raupp Ferreira | Demo principal: compra com RabbitMQ parado, estatística desatualizada, evento pendente, recuperação |
| 12:00–13:30 | Lucas Raupp Ferreira | Resultados: 15.000 / 256; recuperação 5.000 em 73,672 s; otimização 81,71%; limitação do lock |
| 13:30–14:30 | Victor Valentim Brignoli | README, documentação, scripts, evidências e limitações |
| 14:30–15:00 | João Victor | Conclusão e margem de segurança |

Todos devem conhecer os detalhes das cartas e das regras, independentemente de quem fala.

## 2. Preparação e ensaio

Antes da aula, teste o repositório público em clone limpo (preferencialmente outro computador), `docker compose up` sem ajustes externos, e a suíte integrada (`python scripts/testar_etapa7.py --recriar`, somente em ambiente de desenvolvimento). Não execute testes extremos durante a apresentação. Confirme que as três migrations foram aplicadas e que a API responde, o RabbitMQ tem consumidor ativo e o backlog global é zero. Use dados exclusivos e uma sessão futura. Guarde capturas reais da demo bem-sucedida e dos relatórios para contingência; não apresente capturas como execução ao vivo.

Nos 5 min de organização, abra terminal na raiz, Swagger (`http://127.0.0.1:8080/swagger-ui.html`), RabbitMQ (`http://127.0.0.1:15672`, credenciais locais `cinema` / `cinema-local`), README e [resultados](resultados-benchmark-n3.md). Deixe o Docker já construído, sem depender de download ao vivo. Abra um segundo terminal para logs. Confira:

```powershell
docker compose ps
docker compose logs --tail=80 api
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT count(*) FROM evento_outbox o LEFT JOIN evento_processado p ON p.evento_id=o.id WHERE o.publicado_em IS NULL OR p.evento_id IS NULL;"
```

A última consulta deve retornar zero antes da demo. Se houver eventos legítimos pendentes, investigue; não apague dados ou purgue filas para forçar o resultado. O RabbitMQ deve estar ligado inicialmente. Para demonstrar C5, mostre o Dockerfile multi-stage, `docker-compose.yml`, serviços e o comando único `docker compose up`. Se for necessário reconstruir, faça antes da sessão; mostrar serviços já iniciados não é o mesmo que demonstrar build do zero, por isso ensaie o comando único antes e registre sua execução real.

## 3. Demonstração ao vivo (PowerShell)

Use o terminal na raiz do projeto. Execute os blocos em sequência, conferindo o resultado de cada um. Os comandos são um roteiro proposto, não uma execução já validada neste ambiente. O horário é criado a partir do relógio local; confirme que é futuro também no container. Não execute na base de produção.

### 3.1 Criar dados exclusivos

```powershell
$api = 'http://127.0.0.1:8080'
$tag = 'N3-demo-' + (Get-Date -Format 'yyyyMMdd-HHmmss')
$inicio = (Get-Date).AddDays(2).ToString('yyyy-MM-ddTHH:mm:ss')
function Post-Cinema($rota, $dados) {
    Invoke-RestMethod -Uri "$api/$rota" -Method Post -ContentType 'application/json' -Body ($dados | ConvertTo-Json -Depth 8 -Compress)
}
$f = Post-Cinema 'filmes' @{titulo=$tag; duracaoMinutos=90}
$s = Post-Cinema 'salas' @{nome=$tag; capacidade=10}
$se = Post-Cinema 'sessoes' @{filmeId=$f.id; salaId=$s.id; inicio=$inicio; precoInteira=30}
$fid = $f.id; $sid = $s.id; $id = $se.id
$se | ConvertTo-Json -Depth 8
Invoke-RestMethod "$api/sessoes?filmeId=$fid&page=0&size=5&sort=id,asc" | ConvertTo-Json -Depth 8
```

Mostre `content`, paginação e filtro. Para usar Swagger em vez de terminal, replique os mesmos corpos, substituindo IDs pelos retornados. Os IDs não são fixos.

### 3.2 Compra inicial e projeção atualizada

```powershell
$p = Post-Cinema 'pedidos' @{sessaoId=$id; ingressos=@(@{tipo='INTEIRA'},@{tipo='MEIA'})}
$p | ConvertTo-Json -Depth 8
Invoke-RestMethod "$api/sessoes/$id/estatisticas" | ConvertTo-Json -Depth 8
```

A compra retorna HTTP 201, total 45, dois ingressos. No Swagger, mostre o status explicitamente. Repita o GET até `ATUALIZADA`: capacidade 10, vendidos 2, inteira 1, meia 1, disponíveis 8, receita 45, ocupação 20%. Não prossiga à falha do broker antes de a projeção inicial estar atualizada. `Invoke-RestMethod` mostra o corpo, não o status HTTP; use Swagger ou `Invoke-WebRequest` para evidenciar o status.

### 3.3 Regras de negócio

Com a mesma sessão e dados, cada operação abaixo deve retornar 400; no PowerShell, o erro é esperado e será exibido pelo cliente. Use o Swagger para mostrar a resposta estruturada e a mensagem específica. Nenhuma compra adicional deve ser persistida.

| Regra | Requisição | Motivo |
|---|---|---|
| R1 | POST `/pedidos`: mesmo `sessaoId`, quatro itens `MEIA` | Já existe uma meia; cota total = 4; a tentativa ultrapassa a cota, rollback integral |
| R2 | POST `/sessoes`: mesmo filme/sala, início 30 minutos depois de `$inicio`, preço 30 | Filme de 90 min + 20 min de limpeza |
| R3 | POST `/pedidos`: mesmo `sessaoId`, sete itens `INTEIRA` | Máximo 6 por pedido |

```powershell
try { Post-Cinema 'pedidos' @{sessaoId=$id; ingressos=@(1..4 | ForEach-Object { @{tipo='MEIA'} })} } catch { $_.ErrorDetails.Message }
try { Post-Cinema 'sessoes' @{filmeId=$fid; salaId=$sid; inicio=([datetime]::Parse($inicio).AddMinutes(30).ToString('yyyy-MM-ddTHH:mm:ss')); precoInteira=30} } catch { $_.ErrorDetails.Message }
try { Post-Cinema 'pedidos' @{sessaoId=$id; ingressos=@(1..7 | ForEach-Object { @{tipo='INTEIRA'} })} } catch { $_.ErrorDetails.Message }
Invoke-RestMethod "$api/sessoes/$id/estatisticas" | ConvertTo-Json -Depth 8
```

A projeção deve permanecer em 2 ingressos / R$ 45. Se algum teste inesperadamente passar, não continue usando esses valores esperados: investigue ou crie nova sessão de demo.

### 3.4 Carta secreta: falha e recuperação

Antes de parar o broker, mostre a fila `cinema.sessoes.estatisticas`, seus consumidores e logs reais. A fila pode estar vazia porque o processamento é rápido.

```powershell
docker compose stop rabbitmq
docker compose ps
$body = @{sessaoId=$id; ingressos=@(@{tipo='INTEIRA'})} | ConvertTo-Json -Depth 8 -Compress
$res = Invoke-WebRequest -UseBasicParsing -Uri "$api/pedidos" -Method Post -ContentType 'application/json' -Body $body
$res.StatusCode
$res.Content
$p2 = $res.Content | ConvertFrom-Json
Invoke-RestMethod "$api/sessoes/$id/estatisticas" | ConvertTo-Json -Depth 8
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT id,sessao_id,publicado_em,tentativas FROM evento_outbox WHERE sessao_id=$id ORDER BY id DESC LIMIT 5;"
```

Mostre HTTP 201 e novo pedido de R$ 30 enquanto RabbitMQ está parado. A projeção ainda mostra 2 ingressos e R$ 45, com `DESATUALIZADA`; o novo evento apresenta `publicado_em` nulo. O PostgreSQL permaneceu disponível. A compra não espera o broker. O estado `DESATUALIZADA` indica falta de recibos, não é um indicador direto de saúde do broker.

```powershell
docker compose start rabbitmq
Invoke-RestMethod "$api/sessoes/$id/estatisticas" | ConvertTo-Json -Depth 8
```

Repita o GET até `ATUALIZADA` (não prometa prazo fixo): 3 vendidos, 2 inteiras, 1 meia, 7 disponíveis, ocupação 30%, receita 75. Enquanto aguarda, mostre o diagrama e explique retry e idempotência. Não reinicie a API. Em outro terminal:

```powershell
docker compose logs --tail=80 api
docker compose exec -T postgres psql -U projeto -d projeto -c "SELECT o.id,o.sessao_id,o.publicado_em,p.processado_em FROM evento_outbox o LEFT JOIN evento_processado p ON p.evento_id=o.id WHERE o.sessao_id=$id ORDER BY o.id DESC LIMIT 5;"
```

A consulta com `$id` deve ser executada no terminal em que a variável foi definida, ou substituir pelo ID real. `publicado_em` comprova publicação registrada; `processado_em` comprova recibo do consumer. Se o broker não voltar no tempo disponível, diga que a recuperação ainda está pendente; mostre as evidências históricas e reative o serviço. Não simule resultado como se fosse real.

Depois da apresentação, se quiser limpar somente os dados desta demo, confira os IDs e exclua os pedidos da sessão antes da sessão, filme e sala. Preserve os eventos técnicos. Não use `down -v`. Nunca limpe dados de terceiros.

## 4. Material visual sugerido (7 telas/slides, se desejado)

1. Título, equipe e contribuições reais.
2. Cinema: R1/R2/R3, cinco entidades e estatísticas.
3. Arquitetura em camadas e Docker: API, PostgreSQL, RabbitMQ.
4. Outbox: mesma transação para compra/evento; publicação e consumo independentes.
5. Demo ao vivo (Swagger/PowerShell, painel, PostgreSQL).
6. Resultados: 15.000/256, 5.000 eventos recuperados, 120,935 → 22,114 s, p95 e contenção.
7. README, limites e conclusão.

Use os diagramas existentes em [arquitetura](arquitetura.md) e [modelo de domínio](modelo-de-dominio.md). Não leia código inteiro ou rode benchmark extremo ao vivo. Mostre pequenos trechos de `PedidoService`, `Outbox`, `EventoProducer`, `EventoConsumer`, `ProcessamentoEvento`, `EscritaCinema`, `SessaoEstatisticasService` quando necessário.

## 5. Perguntas técnicas para ensaiar

| Pergunta | Resposta esperada |
|---|---|
| Por que não publicar diretamente na compra? | Há risco de gravar compra sem evento ou bloquear a requisição. Outbox na mesma transação elimina essa janela entre os registros no banco, e a publicação acontece depois. |
| O que acontece se o RabbitMQ cair? | Compra válida depende apenas do PostgreSQL; evento fica pendente. Producer tenta novamente; projeção fica desatualizada até processar. |
| E se a API cair depois do commit e antes da publicação? | Evento persistido; novo processo pode retomá-lo. Teste de restart verificou isso. |
| E se o broker confirmar, mas a aplicação cair antes de marcar publicação? | Pode publicar novamente; recibo por ID impede efeitos duplicados no consumer. |
| ACK do producer é igual ao ACK do consumer? | Não. Publisher confirm + ausência de retorno indica aceitação/roteamento; ACK do consumer ocorre após retorno bem-sucedido do processamento transacional. |
| Como evita duplicatas? | PK em `evento_processado`, INSERT ON CONFLICT DO NOTHING; recibo e projeção atômicos. Não é idempotência de POST repetido pelo cliente. |
| E eventos fora de ordem? | Recálculo a partir do estado atual persistido, não deltas; lock evita corrida de gravação. Não exige ordem global de entrega. |
| O consumer é separado? | Listener e fluxo de execução próprios, assíncronos e desacoplados do HTTP/producer; mesma JVM, não um serviço em container próprio. Não afirmar que é microsserviço. |
| Mensagens inválidas? | Validação do par evento/sessão, rejeição; falhas recuperáveis têm tentativas limitadas; DLQ recebe falhas finais quando aplicável. Reprocessamento manual. |
| Como protege lotação e meia-entrada? | Lock transacional compartilhado antes das escritas e validações sobre dados persistidos; rollback se regra falhar. |
| Por que a API não é ilimitadamente escalável? | Lock global serializa escritas e consumer. Até nove de dez conexões aguardaram o lock. Com 256 workers, p95 chegou a 6,295 s na disputa de cota. |
| Por que não aumentar o pool ou paralelizar o consumer? | Mais conexões/threads não removem a seção crítica; podem aumentar contenção. Locks granulares exigiriam análise de operações multissessão e novas validações. |
| Como otimizou a recuperação? | Lote de 20 para 100, intervalo de 2 s para 500 ms, configuráveis; mesmo teste de 1.000 eventos passou de 120,935 para 22,114 s. Vazão HTTP piorou nessa execução; não afirmar ganho geral. |
| 160,48 req/s são compras por segundo? | Não. É pico de uma fase, incluindo HTTP 201 e 400 esperados. 256 workers não são 15.000 usuários simultâneos. |
| O que significa tempo real? | Processamento assíncrono próximo do momento da operação; consistência eventual, sem prazo rígido. |
| Zero perdas significa exatamente uma vez? | Não. Nenhuma perda detectada nos casos testados. Duplicatas possíveis, efeitos idempotentes; não há garantia contra perda física dos volumes. |
| Por que Flyway e Docker? | Reprodutibilidade da infraestrutura e schema versionado; migrations V1/V2/V3, sem configuração manual extra. |
| E se PostgreSQL cair? | API depende dele para escrita consistente; tolerância demonstrada é à falha do broker, não alta disponibilidade do banco. |

## 6. Checklist de entrega e contingência

- [ ] Confirmar suíte integrada na versão final e execução `--recriar` (não confirmadas separadamente nos relatórios recebidos).
- [ ] Confirmar repositório público e commit/push do código e documentação final; testar clone limpo.
- [ ] Conferir README, links e Mermaid renderizados; revisar JSONs antes de publicar.
- [ ] Ensaiar todos os blocos da demo em ambiente local; registrar IDs e evidências reais.
- [ ] Ajustar a divisão de falas às contribuições reais; todos os integrantes presentes.
- [ ] Ensaiar 15 minutos com cronômetro, priorizar C5 e C★.
- [ ] Se RabbitMQ não recuperar, iniciar novamente e verificar logs; mostrar evidência histórica sem fingir sucesso.
- [ ] Manter um segundo computador/clone e capturas reais como contingência. Capturas não substituem a exigência de demonstração ao vivo.
