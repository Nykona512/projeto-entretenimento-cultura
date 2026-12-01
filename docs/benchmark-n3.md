# Benchmark e ajustes do Outbox — N3

## Referência medida (antes da otimização)

Relatórios fornecidos pela equipe em 30/11/2026, usando IPv4 (`127.0.0.1`), lote 20 e intervalo de 2000 ms. Os testes anteriores via `localhost` tinham atraso no cliente Python e não são a referência comparativa.

| Relatório local | POSTs por fase / workers | POSTs totais | Vazão agregada (req/s) | Pico de vazão (req/s) | Pior p95 (ms) | Recuperação (s) | Eventos recuperados |
|---|---:|---:|---:|---:|---:|---:|---:|
| `carga-n3-ipv4.json` | 100 / 12 | 300 | 93,84 | 107,07 | 309,54 | 24,168 | 100/100 |
| `carga-n3-estresse-ipv4.json` | 500 / 32 | 1500 | 114,30 | 126,78 | 543,06 | 66,969 | 500/500 |
| `carga-n3-intensivo-ipv4.json` | 1000 / 64 | 3000 | 120,88 | 138,25 | 1907,75 | 120,935 | 1000/1000 |

As três execuções foram aprovadas, com 2400 HTTP 201 e 2400 HTTP 400 esperados, sem HTTP 500; as duas últimas validaram a DLQ. As cópias públicas dos relatórios estão em [evidências](evidencias-n3/README.md), com as métricas preservadas e os identificadores de containers removidos dos três relatórios monitorados. A vazão agregada é total de POSTs dividido pela soma das durações das três fases, não o tempo completo do teste. O pior p95 é o maior p95 das fases, não um percentil global. Como volume e concorrência variaram juntos, a saturação é uma hipótese, não um limite demonstrado.

## Ajuste controlado

| Variável de ambiente | Original | Novo padrão | Faixa aceita |
|---|---:|---:|---:|
| `CINEMA_OUTBOX_LOTE` | 20 | 100 | 1–500 eventos |
| `CINEMA_OUTBOX_INTERVALO_MS` | 2000 | 500 | 100–60000 ms |

O producer mantém `fixedDelay`, espera até 5 s pela confirmação de cada publicação após o envio, verifica ACK e ausência de retorno, e encerra o lote quando uma tentativa falha (evento adiado por 10 s). O atraso inicial de 2 s permanece. O lote é passado como parâmetro JDBC; nenhum SQL é construído por concatenação. Não houve alteração nas migrations, no lock global, nos Services, na DLQ ou no consumer. Não há paralelização adicional do producer. Um lote maior pode aumentar competição com o consumer e a API; compare resultados reais antes de concluir.

Para 1000 eventos elegíveis sem falhas, os intervalos entre lotes da configuração antiga somam pelo menos 98 s (49 × 2 s). Na nova configuração, somam pelo menos 4,5 s (9 × 0,5 s), se todos os lotes estiverem completos. Isso não inclui publicação, consumo, I/O, reconexão nem retry; não é uma previsão de recuperação.

## Validação e comparação

Execute na raiz do projeto, em PowerShell, somente com a stack local e sem outras operações. Não use `down -v`. Após construir, confirme o log `Outbox: lote=100, intervalo=500 ms.`. Os valores podem vir do ambiente ou de `.env`; para a comparação controlada fixe-os explicitamente:

```powershell
$env:CINEMA_OUTBOX_LOTE = '100'
$env:CINEMA_OUTBOX_INTERVALO_MS = '500'
docker compose up --build -d
python scripts/testar_etapa7.py --recriar
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 64 --timeout 600 --dlq --relatorio carga-n3-otimizado-1000-64.json
```

Execute um comando por vez; só prossiga após verificar que o comando anterior terminou com sucesso. O teste aguarda o backlog global zerar antes e depois da execução aprovada. A recuperação medida exclui a limpeza; cancelamentos geram eventos adicionais que também precisam ser drenados. Caso existam eventos legítimos sem recibo, não exclua o histórico nem purgue filas para forçar aprovação: investigue o Outbox, os logs e a DLQ. Se falhar, preserve o relatório e os logs e não prossiga para uma carga maior.

Para reproduzir o perfil original com os mesmos scripts novos (opcional, comparação mais rigorosa):

```powershell
$env:CINEMA_OUTBOX_LOTE = '20'
$env:CINEMA_OUTBOX_INTERVALO_MS = '2000'
docker compose up -d --no-deps --force-recreate api
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 64 --timeout 600 --dlq --relatorio carga-n3-referencia-1000-64.json
```

Restaure o perfil otimizado antes de continuar:

```powershell
$env:CINEMA_OUTBOX_LOTE = '100'
$env:CINEMA_OUTBOX_INTERVALO_MS = '500'
docker compose up -d --no-deps --force-recreate api
```

## Curva de concorrência e resistência

Mantenha 1000 POSTs por fase (3000 no total). Execute as linhas individualmente e pare se houver falhas, pressão de recursos preocupante ou piora acentuada de latência. Repita idealmente três vezes cada configuração com relatórios distintos, sem monitoramento na comparação principal. Não confunda workers com usuários simultâneos reais ou throughput misto com compras bem-sucedidas por segundo.

```powershell
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 32 --timeout 600 --relatorio carga-n3-curva-32.json
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 64 --timeout 600 --relatorio carga-n3-curva-64.json
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 128 --timeout 600 --relatorio carga-n3-curva-128.json
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 256 --timeout 600 --relatorio carga-n3-curva-256.json
```

Compare vazão e p95/p99 por fase, em especial com broker ligado. Se dobrar concorrência quase não aumenta vazão, mas eleva latência, prefira o nível anterior. Os limiares não são critérios oficiais. Só então aumente a quantidade de requisições, mantendo a concorrência escolhida (32 é exemplo):

```powershell
python scripts/testar_carga_n3.py --requisicoes 2000 --concorrencia 32 --timeout 900 --dlq --relatorio carga-n3-6000.json
python scripts/testar_carga_n3.py --requisicoes 5000 --concorrencia 32 --timeout 1800 --dlq --relatorio carga-n3-15000.json
```

O último cenário prevê 15000 tentativas, 7500 compras, 7500 rejeições e 5000 novos eventos a recuperar após a falha do broker. O teste pode consumir recursos e gerar muitos registros de auditoria, inclusive da limpeza. O timeout é por espera de drenagem, não por execução total; requisições HTTP continuam com timeout de 30 s. Após erro inesperado, não são iniciados novos POSTs e o teste reprova; os POSTs em voo não são cancelados. Não há interrupção automática baseada em CPU/RAM ou percentis. Em caso de interrupção manual, confira a limpeza e o estado do broker.

## Diagnóstico opcional

```powershell
python scripts/testar_carga_n3.py --requisicoes 1000 --concorrencia 64 --timeout 600 --monitorar --dlq --relatorio carga-n3-diagnostico-64.json
```

A coleta amostra, em segundo plano, `docker stats` (CPU, memória, I/O, rede) e `pg_stat_activity` (conexões e esperas por locks, inclusive advisory locks), e conta eventos sem publicação e publicados sem recibo. Registra fase no início/fim da amostra, duração e eventuais erros. O intervalo alvo é 2 s, limitado pelo tempo dos comandos, com até 1000 amostras. Fases curtas podem não ser amostradas. A coleta tem custo próprio, não mede diretamente a espera no pool Hikari e não constitui perfil contínuo. Use um diagnóstico separado das comparações principais. Erros de coleta ficam registrados e não reprovam sozinhos as verificações funcionais.

O objetivo é demonstrar resiliência e medir a recuperação sem comprometer consistência. A configuração nova foi validada pela equipe em cinco execuções, incluindo 15.000 POSTs com 32 e 256 workers. A curva planejada não foi executada em condições totalmente idênticas nem com repetições suficientes para afirmar um limite absoluto. Consulte os [resultados consolidados](resultados-benchmark-n3.md) para os valores medidos e limitações. Não é necessário executar novos testes extremos antes da entrega.
