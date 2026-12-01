# Resultados consolidados — N3

Execuções locais da equipe em 30/11/2026. Fontes: relatórios JSON em [evidências](evidencias-n3/README.md), provenientes das execuções reais; três cópias públicas foram sanitizadas sem alterar as métricas. Escopo: API de cinema, PostgreSQL e RabbitMQ no Docker, com Python via IPv4. Hardware exato e número de CPUs não foram informados. O monitor registrou limite de memória de 7,692 GiB por container.

## 1. Síntese

Oito testes IPv4 aprovados: **43.800 tentativas de compra, 21.900 HTTP 201, 21.900 HTTP 400 esperados, nenhum outro código HTTP registrado, 14.600 eventos pendentes recuperados**. Cada teste inclui três fases de POST, e os valores são somas de execuções distintas. Não representam usuários simultâneos ou pedidos mantidos após limpeza. A maior concorrência foi 256 workers e a maior vazão de uma fase foi 160,48 req/s. Nos cinco testes após a otimização, o backlog global de publicação e recibos terminou em zero; nos três anteriores esse campo não era registrado. DLQ validada em sete dos oito relatórios IPv4; o teste inicial não a habilitou. Os scripts verificaram integridade, recuperação após reinício da API e idempotência.

## 2. Resultados por execução

| Relatório | Lote / intervalo (ms) | POSTs | Workers | Vazão agregada (req/s) | Pico (req/s) | Pior p95 (ms) | Pior p99 (ms) | Recuperação (s) | Eventos recuperados | Backlog final |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| [Inicial](evidencias-n3/carga-n3-ipv4.json) | 20 / 2000 | 300 | 12 | 93,84 | 107,07 | 309,54 | 405,19 | 24,168 | 100 | n/d |
| [Estresse](evidencias-n3/carga-n3-estresse-ipv4.json) | 20 / 2000 | 1.500 | 32 | 114,30 | 126,78 | 543,06 | 652,64 | 66,969 | 500 | n/d |
| [Intensivo original](evidencias-n3/carga-n3-intensivo-ipv4.json) | 20 / 2000 | 3.000 | 64 | 120,88 | 138,25 | 1.907,75 | 2.262,59 | 120,935 | 1.000 | n/d |
| [Intensivo otimizado](evidencias-n3/carga-n3-otimizado-1000-64.json) | 100 / 500 | 3.000 | 64 | 99,36 | 132,59 | 2.632,74 | 3.297,20 | 22,114 | 1.000 | 0 |
| [Extremo 32](evidencias-n3/carga-n3-extremo-5000-32.json) | 100 / 500 | 15.000 | 32 | 125,93 | 154,35 | 557,21 | 846,91 | 82,930 | 5.000 | 0 |
| [Saturação 128](evidencias-n3/carga-n3-saturacao-128.json) | 100 / 500 | 3.000 | 128 | 143,86 | 150,06 | 1.467,21 | 1.618,21 | 27,173 | 1.000 | 0 |
| [Saturação 256](evidencias-n3/carga-n3-saturacao-256.json) | 100 / 500 | 3.000 | 256 | 126,59 | 141,82 | 3.538,77 | 3.665,80 | 24,101 | 1.000 | 0 |
| [Extremo final 256](evidencias-n3/carga-n3-extremo-final-5000-256.json) | 100 / 500 | 15.000 | 256 | 126,80 | 160,48 | 6.294,55 | 6.833,25 | 73,672 | 5.000 | 0 |

Vazão agregada = total de POSTs / soma das durações das três fases; não inclui preparação, drenagem, restart, verificação, DLQ ou limpeza. Pico = maior vazão de uma fase, não capacidade sustentável nem exclusivamente compras aprovadas. Pior p95/p99 = maior percentil das três fases, não percentil global. Latências começam quando o worker inicia o POST, sem tempo de espera por um worker livre. Os dois relatórios históricos via localhost estão preservados, mas excluídos dos totais por causa do atraso de aproximadamente 2 s diagnosticado no cliente Python. Os três primeiros relatórios IPv4 não registram configuração do Outbox: 20/2000 é a configuração original do código, não um campo medido nesses JSONs.

## 3. Otimização do Outbox

Comparação com 1.000 POSTs por fase e 64 workers: recuperação de 1.000 eventos caiu de 120,935 s para 22,114 s (redução de 81,71%; taxa efetiva de 8,27 para 45,22 eventos/s, cerca de 5,47 vezes). Vazão HTTP agregada caiu de 120,88 para 99,36 req/s (17,81%) nessa comparação. Uma execução por configuração, versões de script distintas e histórico do banco variável: não atribuir toda a diferença exclusivamente ao ajuste. O resultado motivou manter 100/500; não houve alteração no lock ou no consumer.

## 4. Último teste — 15.000 tentativas, 256 workers

| Fase | HTTP 201 | HTTP 400 | Duração (s) | req/s | p50 (ms) | p95 (ms) | p99 (ms) | Máximo (ms) |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| broker ligado — disputa da lotação | 2500 | 2500 | 32,889 | 152,02 | 1.643,88 | 3.180,90 | 3.680,65 | 4.541,55 |
| broker desligado — disputa da cota | 2000 | 3000 | 54,249 | 92,17 | 2.070,02 | 6.294,55 | 6.833,25 | 7.285,07 |
| broker desligado — completar lotação | 3000 | 2000 | 31,157 | 160,48 | 2.074,62 | 2.318,18 | 2.714,01 | 3.774,09 |

Recuperação de 5.000 eventos em 73,672 s (67,87 eventos/s efetivos, inclui recuperação do broker e consumo). Todos os 15.000 POSTs foram enviados. DLQ validada, backlog final zero. A segunda sessão teve 3.000 inteiras e 2.000 meias, total de R$ 120.000,00 antes do cancelamento usado na validação da DLQ, conforme as verificações do script.

Comparação com o teste de mesmo volume e 32 workers: a vazão agregada subiu de 125,93 para 126,80 req/s (+0,69%), enquanto o pior p95 passou de 557,21 para 6.294,55 ms (11,30 vezes). Apenas o teste de 256 workers teve monitoramento; variação de recursos e histórico também podem interferir. Não é uma medição isolada do efeito de concorrência.

## 5. Monitoramento

| Indicador | 128 workers / 3.000 POSTs | 256 workers / 3.000 POSTs | 256 workers / 15.000 POSTs |
|---|---:|---:|---:|
| Amostras totais | 50 | 49 | 134 |
| Amostras iniciadas em fase de compra | 11 | 12 | 58 |
| Dessas, com espera por advisory lock | 10 | 11 | 58 |
| Maior número de conexões cliente | 10 | 10 | 10 |
| Maior número aguardando advisory lock | 9 | 9 | 9 |
| Pico de CPU API | 416,26% | 431,47% | 445,68% |
| Pico de CPU PostgreSQL | 51,86% | 47,03% | 86,05% |
| Pico de CPU RabbitMQ | 252,61% | 271,63% | 271,12% |
| Pico de memória API (% limite) | 8,11% | 7,92% | 9,39% |
| Pico de memória PostgreSQL (% limite) | 0,75% | 0,77% | 0,79% |
| Pico de memória RabbitMQ (% limite) | 2,89% | 3,13% | 2,78% |

CPU Docker pode ultrapassar 100% quando utiliza múltiplos núcleos. Amostragem não é perfil contínuo, não mede diretamente espera no pool Hikari e termina antes da limpeza. Não há dados suficientes para afirmar ausência de saturação de CPU ou memória do host. No teste final, o pico observado de eventos sem publicação foi 5.000; de publicados sem recibo, 690. São máximos de amostras, não necessariamente simultâneos.

**Diagnóstico:** contenção do advisory lock comprovada nas amostras. O lock global protege as regras do cinema e a consistência da projeção. Não se determinou a contribuição exata de cada componente para a latência nem a capacidade sustentável em produção. O consumer e o producer podem acumular trabalho temporariamente; a recuperação foi completa nos cenários testados. A recomendação é preservar o código atual para a entrega. Uma evolução futura poderia explorar locks por sessão com ordem de aquisição e testes de transferências e operações multissessão.

## 6. Reprodutibilidade e limites

Ver [benchmark](benchmark-n3.md) e [teste de carga](testes-carga-n3.md). O último comando utilizado foi:

```powershell
python scripts/testar_carga_n3.py --requisicoes 5000 --concorrencia 256 --timeout 1800 --dlq --monitorar --relatorio carga-n3-extremo-final-5000-256.json
```

Não é necessário reproduzir o teste extremo durante os 15 minutos de apresentação. O teste manipula a stack de desenvolvimento, reinicia a API, cria e limpa dados de negócio e mantém eventos/recibos e a mensagem inválida de teste na DLQ. Não use em produção. A aprovação comprova os casos verificados, não uma garantia de exatamente uma vez, alta disponibilidade, latência máxima, ausência universal de perda ou capacidade ilimitada. A nota final depende do professor.

