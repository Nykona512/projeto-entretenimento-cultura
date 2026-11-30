# Pacote `api`

Ponto de entrada: `Application.java`. O Spring detecta os componentes nos subpacotes.

| Pacote | Responsabilidade |
|---|---|
| `controller` | HTTP, validação de entrada e tratamento de erros |
| `service` | Regras de negócio, transações e consultas |
| `repository` | Persistência JPA e consultas técnicas JDBC |
| `model` | Cinco entidades JPA e tipo de ingresso |
| `dto` | Contrato JSON de entrada e saída |
| `mapper` | Conversão de entidades em respostas |
| `config` | OpenAPI, topologia AMQP e inicialização do listener |
| `mensageria` | Outbox, producer, consumer e projeção assíncrona |

Veja [arquitetura](../../../../docs/arquitetura.md).
