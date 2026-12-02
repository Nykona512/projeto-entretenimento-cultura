# Arquitetura — Sistema de Ingressos de Cinema (N3)

Este documento descreve a implementação existente. O [README](../README.md) apresenta a visão geral do sistema e as instruções de execução; o [modelo de domínio](modelo-de-dominio.md) detalha o banco; o [contrato](contrato-da-api.md) detalha as rotas.

## 1. Camadas e execução

Para facilitar a leitura, a arquitetura é apresentada em três perspectivas: camadas da API, infraestrutura Docker e processamento assíncrono. As setas de cada diagrama têm um significado próprio, indicado no texto.

### 1.1. Camadas da API (fluxo HTTP)

```mermaid
flowchart TD
    CLIENTE["Cliente HTTP / Swagger / Postman"]
    CTRL["Controller — rotas e validação de DTOs"]
    SERV["Service — regras de negócio e transações"]
    REPO["Repository — JPA / JDBC"]
    DB[("PostgreSQL")]

    CLIENTE -->|Requisição HTTP| CTRL
    CTRL --> SERV
    SERV --> REPO
    REPO --> DB
```

As setas representam o caminho principal de uma requisição, não a direção da resposta. O resultado retorna pelas mesmas camadas até o cliente. Os Services utilizam os Mappers nas operações de domínio para converter entidades em DTOs de resposta; na consulta de estatísticas, o Service monta o DTO diretamente. `ApiExceptionHandler` centraliza o tratamento dos erros previstos. As entidades JPA e os DTOs são modelos de dados, não etapas adicionais do fluxo.

Nas escritas que afetam estatísticas, o Service também chama `Outbox` na mesma transação. Esse caminho complementar está detalhado na seção de mensageria; nenhuma requisição HTTP precisa enviar mensagens diretamente ao RabbitMQ.

| Pacote | Responsabilidade |
|---|---|
| `api.controller` | Rotas REST, HTTP e `ApiExceptionHandler` |
| `api.dto` | Contratos de entrada, saída, erro e paginação |
| `api.service` | Regras, transações, validação de vínculos, bloqueio de escritas e cálculo de campos derivados |
| `api.repository` | Persistência das entidades JPA e consulta da projeção por JDBC |
| `api.model` | Cinco entidades do domínio e enum de ingresso |
| `api.mapper` | Conversão das entidades em respostas |
| `api.config` | Swagger, topologia RabbitMQ e inicialização periódica |
| `api.mensageria` | Outbox, contrato do evento, producer, consumer e processamento transacional |

### 1.2. Infraestrutura e containers (C5)

```mermaid
flowchart TD
    CLIENTE["Cliente no host"]
    subgraph STACK["Docker Compose — projeto-final"]
        API["api — Spring Boot"]
        PG[("postgres — PostgreSQL 16")]
        MQ["rabbitmq — RabbitMQ 4.2"]
        VP["Volume postgres_data"]
        VM["Volume rabbitmq_data"]

        API -->|JDBC 5432| PG
        API -. AMQP 5672 .-> MQ
        PG --- VP
        MQ --- VM
    end
    CLIENTE -->|HTTP 8080| API
```

A seta contínua entre a API e o PostgreSQL indica uma dependência indispensável para as operações do domínio. A seta tracejada indica uma conexão AMQP recuperável em segundo plano: o broker não é pré-requisito de inicialização da API. As linhas sem seta ligam os serviços aos seus volumes persistentes. Os números nas conexões internas são portas dos containers, não portas publicadas no host.

O Dockerfile usa dois estágios: Maven 3.9.12/JDK 21 compila o JAR; Temurin JRE 21 o executa como UID/GID 10001. O Compose publica a API na porta local 8080, PostgreSQL na 5437, AMQP na 5672 e o painel RabbitMQ na 15672, somente em `127.0.0.1`.

A API usa `postgres:5432` e `rabbitmq:5672` na rede interna. `depends_on` aguarda somente o healthcheck do PostgreSQL. Flyway aplica V1, V2 e V3; Hibernate valida as tabelas mapeadas. A topologia AMQP é inicializada em segundo plano, permitindo que a API inicie mesmo com o broker desligado. Os volumes nomeados do PostgreSQL e do RabbitMQ preservam dados após `docker compose down` sem `-v`.

## 2. Mensageria (C★)

### 2.1. Fluxo assíncrono e fronteiras da compra

A compra e o processamento do evento têm fronteiras distintas. Os diagramas abaixo representam o caminho de sucesso e são complementares.

**A. Compra (requisição HTTP)**

```mermaid
sequenceDiagram
    participant C as Cliente
    participant S as API / Service
    participant DB as PostgreSQL
    C->>S: POST /pedidos
    S->>DB: Gravar pedido, ingressos e evento Outbox
    Note over S,DB: Uma única transação
    DB-->>S: Commit
    S-->>C: HTTP 201
```

A compra é confirmada após o commit, sem chamar o RabbitMQ. A publicação pode começar assim que o evento estiver visível no banco, independentemente do envio da resposta HTTP ao cliente.

**B. Publicação e consumo (segundo plano)**

```mermaid
sequenceDiagram
    participant DB as PostgreSQL
    participant P as EventoProducer
    participant MQ as RabbitMQ
    participant CO as EventoConsumer
    P->>DB: Consultar eventos pendentes
    DB-->>P: Evento da sessão
    P->>MQ: Publicar mensagem persistente
    par Confirmação da publicação
        MQ-->>P: ACK do publisher
        P->>DB: Marcar publicado se não houve retorno
    and Consumo
        MQ->>CO: Entregar mensagem
        CO->>DB: Processar evento em transação
        Note over CO,DB: Recibo e projeção são atômicos
        DB-->>CO: Commit
        CO-->>MQ: ACK da entrega
    end
```

`EventoConsumer` delega o processamento a `ProcessamentoEvento`. O bloco paralelo (`par`) indica que não existe uma ordem obrigatória entre a marcação de publicação e o consumo. São duas confirmações distintas: o broker confirma a publicação ao producer; o consumer confirma a entrega após processar a mensagem. Falhas e duplicatas são tratadas nos cenários abaixo.

### 2.2. Topologia do RabbitMQ

```mermaid
flowchart TD
    P["EventoProducer"] --> E["Exchange principal"]
    E -->|Chave principal| Q["Fila de estatísticas"]
    Q --> CO["EventoConsumer"]
    Q -->|Rejeição sem requeue| X["Exchange de erros"]
    X -->|Chave de erro| D["Fila de erros — DLQ"]
```

| Componente | Nome no código e no broker |
|---|---|
| Exchange principal | `cinema.eventos` |
| Chave principal | `sessao.estatisticas.atualizar` |
| Fila de estatísticas | `cinema.sessoes.estatisticas` |
| Exchange de erros | `cinema.eventos.erros` |
| Chave de erro | `sessao.estatisticas.erro` |
| Fila de erros (DLQ) | `cinema.sessoes.estatisticas.erros` |

As duas exchanges são diretas e as filas são duráveis. O `InicializadorRabbitMq` verifica e declara a topologia, quando necessário, e inicia o listener em segundo plano. A publicação utiliza mensagens persistentes. A mensagem contém somente `eventoId` e `sessaoId`; o `messageId` representa o evento, e o ID de correlação AMQP é diferente a cada tentativa de envio. A DLQ não possui consumidor de reprocessamento automático.

### 2.3. Fronteiras transacionais

1. A criação ou alteração efetiva de uma sessão, assim como as operações de pedido e ingresso que registram eventos, persiste os dados e o Outbox na mesma transação PostgreSQL. A exclusão de uma sessão sem ingressos é uma exceção: remove a projeção pela FK com `ON DELETE CASCADE`, sem criar novo evento. `Propagation.MANDATORY` exige uma transação existente. Uma regra violada reverte a escrita e eventuais registros de evento. Não há chamada ao RabbitMQ na requisição.
2. O producer consulta apenas eventos já confirmados no PostgreSQL e elegíveis para envio. A cada execução busca até o limite configurado (`CINEMA_OUTBOX_LOTE`, padrão 100 eventos); espera a confirmação por até 5 segundos após enviar cada mensagem. Marca `publicado_em` somente com ACK positivo e sem retorno. Se a tentativa falhar, registra a falha, incrementa tentativas, posterga esse evento por 10 segundos e encerra o lote atual. Em caso de interrupção da thread, o evento permanece pendente. A busca é retomada pelo scheduler (delay configurável após a execução anterior (`CINEMA_OUTBOX_INTERVALO_MS`, padrão 500 ms)); não se mantém uma transação aberta enquanto aguarda o broker.
3. O consumidor chama `ProcessamentoEvento` em uma transação. Obtém o mesmo lock PostgreSQL que as escritas do domínio, verifica que evento e sessão correspondem ao Outbox e registra recibo com `ON CONFLICT DO NOTHING`. Se já existir recibo, ignora a duplicata. Caso contrário, recalcula a projeção por agregação SQL e confirma recibo e projeção juntos. No modo de confirmação AUTO do Spring AMQP, o ACK da entrega ocorre após o retorno bem-sucedido do listener, depois do commit; uma duplicata com recibo existente também pode ser confirmada.
4. A projeção é lida por `SessaoEstatisticasRepository` em uma consulta que reúne sessão, métricas e existência de eventos sem recibo no mesmo snapshot. A API não recalcula nem consulta o RabbitMQ durante o GET.

O producer e o consumer são componentes separados, com execução assíncrona em relação às requisições, mas compartilham o mesmo processo/container Spring Boot. O processamento não requer microserviço independente. O recibo pode aparecer antes de o producer marcar a publicação: ambos os caminhos são concorrentes.

### 2.4. Cenários de falha

| Cenário | Comportamento |
|---|---|
| Compra inválida | Transação revertida; nenhum efeito parcial ou novo evento persistido |
| Broker indisponível | Compra válida pode concluir; evento fica persistido e é reenviado posteriormente |
| ACK perdido / falha entre envio e atualização do Outbox | Possível reenvio; recibo impede efeitos duplicados |
| Evento atrasado ou fora de ordem | Recálculo com dados atuais e lock compartilhado evitam sobrescrita com estado antigo |
| Sessão excluída antes de consumir evento | FK remove a projeção; consumidor registra recibo sem recriar a sessão |
| Mensagem inválida ou falhas persistentes | Rejeição sem requeue para eventos inválidos; retry de consumo configurado para até cinco tentativas quando aplicável. A rejeição final sem requeue encaminha para a DLQ; recuperação manual |
| PostgreSQL indisponível | API não consegue garantir as operações do domínio; Outbox não substitui o banco |

O estado `ATUALIZADA` exige projeção e ausência de eventos sem recibo. `DESATUALIZADA` conserva a última projeção; `PENDENTE` distingue ausência de projeção de zero vendas. O estado não mede disponibilidade do broker. A arquitetura admite entrega repetida e não garante processamento em prazo fixo, alta disponibilidade ou entrega exatamente uma vez. A retenção de eventos e recibos é manual nesta versão acadêmica.

## 3. Evidências de execução

Os scripts `scripts/testar_etapa3.py` a `scripts/testar_etapa7.py` cobrem os fluxos funcionais e a infraestrutura local. A equipe confirmou a aprovação dos testes integrados e da mensageria em dois computadores. Consulte [testes-etapa7.md](testes-etapa7.md) para reprodução, persistência opcional e clone limpo. Esta documentação não substitui o teste em execução.

## Desempenho e limites de capacidade

A V3 indexa `evento_outbox(sessao_id, id)`, `ingresso(pedido_id, id)`, `sessao(sala_id, inicio)` e `sessao(filme_id)`. Isso favorece as consultas de pendências, compras e programação; não elimina o custo de verificar o histórico de uma sessão. O SQL por requisição fica desligado por padrão (pode ser ligado com `SPRING_JPA_SHOW_SQL=true`).

O lock transacional global protege a consistência entre vendas, alterações e projeções, mas serializa escritas. O producer aguarda confirmação individual, com lotes limitados, e o consumidor recalcula a projeção. Assim, picos podem acumular eventos no Outbox ou na fila; o tempo de drenagem deve ser medido separadamente da latência HTTP. Não há garantia de throughput, de disponibilidade sob saturação ilimitada, ou de recuperação automática de mensagens definitivamente enviadas à DLQ. Veja [testes-carga-n3.md](testes-carga-n3.md).
