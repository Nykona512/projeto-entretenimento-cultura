# Autoavaliação — Projeto Final N3

**Sistema de Ingressos de Cinema** — SATC, Engenharia de Software, Backend, 2026.2.

Integrantes: Lucas Raupp Ferreira, João Victor e Victor Valentim Brignoli.

Referência: [enunciado oficial da N3](https://github.com/placidodaniel/backend-aulas-satc/blob/main/Projeto%20Final/projeto-final.md), seções 2, 3, 4, 6, 7 e 8. Este documento é uma avaliação interna das evidências da equipe, não uma nota oficial. A autoavaliação anterior (N2) está preservada em [autoavaliacao.md](autoavaliacao.md).

## 1. Rubrica geral

| Critério | Peso máximo | Evidências técnicas |
|---|---:|---|
| Criatividade | 2,0 | Estatísticas assíncronas de receita, ocupação e tipos de ingresso, ligadas a compras, alterações e cancelamentos reais; regras R1–R3 específicas de cinema. `api/mensageria`, `SessaoEstatisticasService`, `testar_etapa5.py`, `testar_etapa6.py`. |
| Tema e aplicação | 1,0 | Cinco entidades do domínio Entretenimento e Cultura, com aplicação de processamento de eventos baseada nos seus dados reais. `api/model`, migrations e [modelo de domínio](modelo-de-dominio.md). |
| Código | 1,0 | Cinco Services com CRUD e Controllers delegando regras, Repositories, DTOs, Mappers e tratamento de erros. `src/main/java/api/`; [contrato](contrato-da-api.md). |
| Documentação | 2,0 | Nove itens do checklist no [README](../README.md), exemplos das 26 operações, diagramas e instruções reproduzíveis. |
| Apresentação | 2,0 | [Slides técnicos](slides-n3.pdf), exemplos REST e roteiros reproduzíveis de demonstração. A autoavaliação técnica não atribui nota à exposição oral. |
| Carta C5 — Arca | 2,0 | Build multi-stage, API e PostgreSQL na stack, inicialização por `docker compose up`. Código em `Dockerfile` e `docker-compose.yml`; funcionamento confirmado pela equipe em dois computadores. |
| Extra — C★ Mensageiro Interestelar | +2,0 | Broker real, producer, consumer assíncrono e compra durante indisponibilidade. `api/mensageria`, `RabbitMqConfig`, V2, testes 5–7. |

A nota regular tem máximo de 10,0. O extra pode acrescentar até 2,0, sem elevar a nota final acima de 10,0. Não se acumula com outros extras. Não se reivindica outra carta nem deploy em produção.

## 2. Evidências de aceite das cartas

| Critério | Implementação | Como demonstrar |
|---|---|---|
| C5 — imagem executável | `Dockerfile`, JAR e JRE 21 | `docker compose up --build`; verificar logs |
| C5 — API e banco | `docker-compose.yml`, `api` e `postgres` | `docker compose ps`, Swagger acessível |
| C5 — comando único | Configuração local versionável e Flyway | Clonar em ambiente limpo e executar `docker compose up` |
| C★ — publicação real | `EventoProducer`, Outbox, confirmação AMQP | Compra válida, painel RabbitMQ, `publicado_em` e log de publicação |
| C★ — consumo assíncrono | `EventoConsumer`, `ProcessamentoEvento` | Log de consumo, `evento_processado` e endpoint de estatísticas |
| C★ — continuidade durante falha | Evento persistido na transação e retries agendados | Desligar broker, realizar compra válida, consultar estatística anterior e reativar broker para observar recuperação |

Integração ao domínio: a C5 empacota o sistema inteiro. A carta secreta usa dados de ingressos reais e calcula métricas úteis para o cinema. A projeção nunca decide se a compra é válida.

## 3. Checklist documental

| Item do enunciado | Local no README |
|---|---|
| Projeto e equipe | Seção 1 |
| Problema, tema e aplicação | Seção 2 |
| Tecnologias | Seção 3 |
| Limitações | Seção 4 |
| Entidades | Seção 5 |
| Rotas e exemplos | Seção 6 |
| Erros HTTP | Seção 7 |
| Execução local | Seção 8 |
| Carta sorteada e implementação | Seção 9 (inclui também a secreta) |

## 4. Validação técnica

A suíte integrada e os testes de mensageria foram executados com sucesso pela equipe em dois computadores. Os resultados quantitativos dos benchmarks estão documentados nos [relatórios de desempenho](evidencias-n3/README.md).

A revisão de robustez acrescentou índices (V3), ajuste do log SQL e um [teste de carga e recuperação](testes-carga-n3.md). Os oito testes IPv4 foram aprovados, totalizando 43.800 tentativas e 14.600 eventos pendentes recuperados. O teste final de 15.000 tentativas com 256 workers aprovou as verificações e terminou com backlog zero. Ver [resultados consolidados](resultados-benchmark-n3.md).

Os relatórios de carga comprovam os cenários registrados, não uma garantia de capacidade ilimitada ou de alta disponibilidade. Esta autoavaliação reúne evidências técnicas, sem atribuir uma nota oficial.
