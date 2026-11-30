# service: as regras do sistema (Aula 07)

É aqui que o sistema decide o que pode e o que não pode acontecer. O Service recebe o pedido do Controller, aplica as regras de negócio e usa o Repository para ler e gravar.

**Na N3:** cada Service implementa `create`, `getAll`, `getOne`, `update` e `delete`. As escritas são transacionais e passam por `EscritaCinema`. Violações de regras retornam 400; conflitos de vínculos retornam 409.

| Faz | Não faz |
|---|---|
| Aplica as regras de negócio que estão no README | Conhecer HTTP (status, `ResponseEntity`) |
| Recebe DTO, pede a conversão ao Mapper e devolve DTO | Devolver entidade para o Controller |
| Busca as outras entidades de que precisa, pelo id | Devolver `null` quando não acha: lança exceção |

**Já vem pronto:** `RecursoNaoEncontradoException`, a classe-mãe dos erros `404` (cada entidade cria a sua, herdando dela), e `RegraDeNegocioException`, para as regras violadas (`400`).

**Para consultar:** `TarefaService` em `Aula 09/exemplo_tarefas_resolvido`.
