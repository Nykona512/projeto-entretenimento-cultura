# Cartas-desafio — implementação

**Projeto:** Sistema de Ingressos de Cinema  
**Disciplina:** Backend — Engenharia de Software (SATC, 2026.2)

## 1. Integrantes

- Lucas Raupp Ferreira
- João Victor
- Victor Valentim Brignoli

## 2. Cartas e aplicação prática

**C5 — Arca (infraestrutura).** O `Dockerfile` multi-stage compila e executa a aplicação com Java 21. O `docker-compose.yml` inicia API, PostgreSQL e RabbitMQ com `docker compose up`, sem compilação manual. Os volumes preservam os dados, e o Flyway aplica as migrations automaticamente.

**C★ — Mensageiro Interestelar (mensageria).** RabbitMQ funciona como broker real. As operações que afetam as estatísticas registram eventos no Transactional Outbox, dentro da transação de negócio. Um producer agendado publica os eventos com confirmação; um consumer assíncrono recalcula as estatísticas a partir dos dados persistidos. A API registra compras válidas mesmo com o broker indisponível, desde que o PostgreSQL esteja disponível. Producer e consumer são componentes distintos na mesma JVM.

**Aplicação prática: Processamento em Tempo Real.** A projeção de vendas e ocupação possui consistência eventual, sem garantia de latência fixa. Utiliza as entidades de negócio existentes.

## 3. Integração ao domínio

| Entidade | Rotas | Responsabilidade |
|---|---|---|
| `Filme` | `/filmes` | CRUD e duração utilizada na programação. |
| `Sala` | `/salas` | CRUD e capacidade utilizada na lotação. |
| `Sessao` | `/sessoes` | CRUD, horários, preços e referência da projeção. |
| `Pedido` | `/pedidos` | CRUD, registro transacional da compra e eventos associados. |
| `Ingresso` | `/ingressos` | CRUD, emissão associada ao pedido e dados de venda. |

A rota `GET /sessoes/{id}/estatisticas` disponibiliza quantidade de ingressos vendidos, inteiras e meias, disponibilidade, receita e ocupação. A disponibilidade para compra é validada diretamente no banco de dados, não pela projeção assíncrona.

As regras R1 (cota de 40% de meias e preço de 50% da inteira), R2 (ausência de sobreposição de sessões, incluindo 20 minutos de limpeza) e R3 (1 a 6 ingressos da mesma sessão por pedido) são aplicadas também às alterações e exclusões pertinentes. As operações que afetam as estatísticas registram eventos na mesma transação.

## 4. Dependências e infraestrutura

O build utiliza Maven 3.9.12 e Java 21. O Maven Wrapper também permite a execução local. O Compose utiliza PostgreSQL 16 e RabbitMQ; as configurações de conexão possuem valores de desenvolvimento e podem ser sobrescritas por variáveis de ambiente.

A dependência de mensageria está no `pom.xml`, com versão gerenciada pelo Spring Boot:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

O agendamento do Spring coordena a publicação periódica. O Outbox, os recibos e a projeção são tabelas técnicas gerenciadas pelo Flyway, sem acrescentar entidades JPA de negócio.

## 5. Decisões técnicas

- **Indisponibilidade do RabbitMQ:** compra e evento são persistidos atomicamente no PostgreSQL. O producer realiza novas tentativas sem bloquear a requisição HTTP.
- **Reentregas:** o consumer usa o ID do evento para deduplicar e recalcula a projeção com os dados atuais; recibo e projeção são gravados atomicamente. Filas duráveis, mensagens persistentes e confirmações AMQP protegem o fluxo nos cenários testados.
- **Inicialização:** a API depende do healthcheck do banco; a conexão com o RabbitMQ e a inicialização do listener são gerenciadas em segundo plano.
- **Integridade:** validações síncronas e lock transacional global protegem a lotação, cota, horários e demais regras. O lock limita o paralelismo das escritas.

## 6. Evidências e reprodução

| Verificação | Referência |
|---|---|
| Inicialização da stack e contrato HTTP | [Validação integrada](testes-etapa7.md) |
| CRUD, filtros, ordenação e regras | [Testes funcionais](testes-etapa3.md) |
| Publicação, consumo, falha e recuperação | [Testes de mensageria](testes-etapa5.md) |
| Projeção e consistência eventual | [Testes de estatísticas](testes-etapa6.md) |
| Concorrência, recuperação e otimização | [Resultados consolidados](resultados-benchmark-n3.md) |

A equipe confirmou o funcionamento dos testes integrados e da mensageria em dois computadores. Os resultados de desempenho estão disponíveis nos [relatórios JSON](evidencias-n3/README.md). Consulte também o [README](../README.md), o [contrato da API](contrato-da-api.md) e a [arquitetura](arquitetura.md).
