# controller: a porta de entrada da API (Aula 07)

É aqui que a requisição HTTP chega. O Controller recebe o pedido, repassa para o Service e devolve a resposta.

**Na N3:** os cinco Controllers expõem POST, GET de coleção com `Pageable` e filtros, GET por ID, PUT e DELETE. O `ApiExceptionHandler` padroniza 400, 404 e 409.

| Faz | Não faz |
|---|---|
| Liga verbo e caminho a um método (`@GetMapping`, `@PostMapping`...) | Regra de negócio |
| Dispara a validação do DTO de entrada (`@Valid`) | Acessar o Repository |
| Escolhe o status HTTP (`200`, `201`, `204`) | Expor entidades de `api.model` (o enum `TipoIngresso` pode ser filtro) |
| Descreve a rota para o Swagger (`@Tag`, `@Operation`) | Montar resposta de erro: isso é do `ApiExceptionHandler` |

**Já vem pronto:** `ApiExceptionHandler`, que transforma os erros em `400`, `404` e `409` no formato único.

**Para consultar:** `TarefaController` em `Aula 09/exemplo_tarefas_resolvido`.
