# Modelo de domínio

| Tabela | Colunas | Relacionamentos |
|---|---|---|
| filme | id (PK), titulo, duracao_minutos | Referenciada por sessao |
| sala | id (PK), nome, capacidade | Referenciada por sessao |
| sessao | id (PK), filme_id (FK), sala_id (FK), inicio, preco_inteira | Filme e sala |
| pedido | id (PK), data_hora, valor_total | Referenciada por ingresso |
| ingresso | id (PK), sessao_id (FK), pedido_id (FK), tipo, valor | Sessão e pedido |

```mermaid
erDiagram
 FILME ||--o{ SESSAO : tem
 SALA ||--o{ SESSAO : recebe
 SESSAO ||--o{ INGRESSO : emite
 PEDIDO ||--|{ INGRESSO : contem
```

As chaves primárias são geradas automaticamente; as FKs são obrigatórias. As tabelas são criadas pela migration `V1__criar_tabelas.sql`. Não há numeração de assentos no escopo atual.

## Tipos principais no Java

| Entidade | Campos e tipos |
|---|---|
| `Filme` | `Long id`, `String titulo`, `Integer duracaoMinutos` |
| `Sala` | `Long id`, `String nome`, `Integer capacidade` |
| `Sessao` | `Long id`, `Filme filme`, `Sala sala`, `LocalDateTime inicio`, `BigDecimal precoInteira` |
| `Pedido` | `Long id`, `LocalDateTime dataHora`, `BigDecimal valorTotal` |
| `Ingresso` | `Long id`, `Sessao sessao`, `Pedido pedido`, `TipoIngresso tipo`, `BigDecimal valor` |

A migration `V1__criar_tabelas.sql` define as cinco tabelas e as chaves estrangeiras.
O acesso a entidades acontece pelos Repositories, enquanto os Controllers utilizam DTOs.

## Relacionamentos JPA na N3

- `Filme.sessoes` ↔ `Sessao.filme`
- `Sala.sessoes` ↔ `Sessao.sala`
- `Sessao.ingressos` ↔ `Ingresso.sessao`
- `Pedido.ingressos` ↔ `Ingresso.pedido`

As coleções `@OneToMany(mappedBy = "...")` são o lado inverso; as FKs continuam nos `@ManyToOne` existentes. Não há cascade de exclusão: o Service controla os vínculos explicitamente. A migration V1 permanece intacta; a V2 adiciona as estruturas técnicas abaixo. O relacionamento 1:N de Pedido para Ingresso representa uma regra do Service (1 a 6 itens), não uma cardinalidade mínima imposta por FK no PostgreSQL.

## Estruturas técnicas de mensageria (V2)

Não são entidades JPA adicionais: `Outbox`, `ProcessamentoEvento` e `SessaoEstatisticasRepository` usam JdbcTemplate para acessá-las.

| Tabela | Colunas e tipos | Restrições |
|---|---|---|
| `evento_outbox` | `id` BIGSERIAL, `sessao_id` BIGINT, `criado_em` TIMESTAMPTZ, `publicado_em` TIMESTAMPTZ, `tentativas` BIGINT, `tentar_apos` TIMESTAMPTZ, `ultimo_erro` VARCHAR(500) | PK `id`; sem FK de sessão de propósito; publicação e erro podem ser nulos |
| `evento_processado` | `evento_id` BIGINT, `processado_em` TIMESTAMPTZ | PK/FK `evento_id` → `evento_outbox.id`; deduplicação |
| `sessao_estatisticas` | `sessao_id` BIGINT, `capacidade` INTEGER, `ingressos_vendidos`, `ingressos_inteira`, `ingressos_meia` BIGINT, `receita_total` NUMERIC, `atualizado_em` TIMESTAMPTZ | PK/FK `sessao_id` → `sessao.id` com ON DELETE CASCADE |

```mermaid
erDiagram
    SESSAO ||--o| SESSAO_ESTATISTICAS : projecao
    EVENTO_OUTBOX ||--o| EVENTO_PROCESSADO : recibo
    EVENTO_OUTBOX {
        bigint id PK
        bigint sessao_id "referencia logica sem FK"
        timestamptz publicado_em
        bigint tentativas
    }
    EVENTO_PROCESSADO {
        bigint evento_id PK, FK
        timestamptz processado_em
    }
    SESSAO_ESTATISTICAS {
        bigint sessao_id PK, FK
        int capacidade
        bigint ingressos_vendidos
        bigint ingressos_inteira
        bigint ingressos_meia
        numeric receita_total
        timestamptz atualizado_em
    }
```

A ligação lógica `evento_outbox.sessao_id` não é FK: eventos e recibos sobrevivem à exclusão da sessão. Cada evento tem no máximo um recibo; cada sessão tem no máximo uma projeção. A V2 cria um índice parcial para publicação pendente e um índice em `ingresso(sessao_id)`, além de gerar eventos iniciais das sessões existentes. O Flyway controla as migrations em sua tabela de histórico própria. São cinco tabelas de negócio e três técnicas, sem contar o histórico Flyway.

A estatística não substitui `ingresso` para validar disponibilidade. O consumidor recalcula a projeção com base nos ingressos atuais, em uma transação que grava também o recibo do evento. Consulte a [arquitetura](arquitetura.md).

A migration `V3__indices_desempenho.sql` acrescenta índices por sessão no Outbox, por pedido nos ingressos e por sala/filme nas sessões. Não modifica tabelas, registros ou constraints das versões anteriores.
