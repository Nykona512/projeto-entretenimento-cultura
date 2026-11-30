# Contrato da API — N3

Base: `http://localhost:8080`. Requisições/respostas JSON (DELETE bem-sucedido: sem corpo). Datas do domínio em ISO 8601 local (`yyyy-MM-ddTHH:mm:ss`); `atualizadoEm` da projeção é UTC. Swagger: `/swagger-ui.html`. OpenAPI: `/v3/api-docs`. Os exemplos concretos de requisição e resposta das 26 operações estão no [README](../README.md#6-rotas-da-api).

## Rotas

São 26 operações REST: 25 CRUD e a consulta `GET /sessoes/{id}/estatisticas` (descrita adiante).

Todas as cinco entidades têm CRUD. Cada linha abaixo representa cinco rotas REST; `/{id}` é anexado ao caminho indicado.

| Recurso | POST (201) | GET (200) | GET /{id} (200) | PUT /{id} (200) | DELETE /{id} (204) |
|---|---|---|---|---|---|
| `/filmes` | `FilmeRequest` | Página de `FilmeResponse` | `FilmeResponse` | `FilmeRequest` → `FilmeResponse` | Sem corpo |
| `/salas` | `SalaRequest` | Página de `SalaResponse` | `SalaResponse` | `SalaRequest` → `SalaResponse` | Sem corpo |
| `/sessoes` | `SessaoRequest` | Página de `SessaoResponse` | `SessaoResponse` | `SessaoRequest` → `SessaoResponse` | Sem corpo |
| `/pedidos` | `PedidoRequest` | Página de `PedidoResponse` | `PedidoResponse` | `PedidoRequest` → `PedidoResponse` | Sem corpo |
| `/ingressos` | `IngressoRequest` | Página de `IngressoResponse` | `IngressoResponse` | `ItemIngressoRequest` → `IngressoResponse` | Sem corpo |

POST devolve o DTO de resposta correspondente. Nenhuma rota retorna entidades JPA.

## DTOs e exemplos de entrada (POST e PUT)

- Filme: `titulo` (não vazio, até 255 caracteres), `duracaoMinutos` (inteiro positivo).
  `{"titulo":"Interestelar","duracaoMinutos":169}`
- Sala: `nome` (não vazio, até 255 caracteres), `capacidade` (inteiro positivo).
  `{"nome":"Sala 1","capacidade":100}`
- Sessão: `filmeId`, `salaId` positivos, `inicio`, `precoInteira` (mínimo 0,01, até 8 dígitos inteiros e 2 decimais).
  `{"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.00}`
- Pedido: `sessaoId`, `ingressos` (lista de 1 a 6 itens com `tipo` igual a `INTEIRA` ou `MEIA`).
  `{"sessaoId":1,"ingressos":[{"tipo":"INTEIRA"},{"tipo":"MEIA"}]}`
- Ingresso (POST): `pedidoId`, `tipo`. Adiciona a um pedido já existente, na mesma sessão.
  `{"pedidoId":1,"tipo":"INTEIRA"}`
- Ingresso (PUT): `tipo`. Não permite mudar o pedido ou a sessão individualmente.
  `{"tipo":"MEIA"}`

IDs e datas dos exemplos são ilustrativos: use IDs reais e sessões futuras para compras. O cliente não informa valor de ingresso ou total do pedido; ambos são calculados pelo Service.

## DTOs de saída — exemplos

- Filme: `{"id":1,"titulo":"Interestelar","duracaoMinutos":169}`
- Sala: `{"id":1,"nome":"Sala 1","capacidade":100}`
- Sessão: `{"id":1,"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.00}`
- Ingresso: `{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.00}`
- Pedido (quando a inteira custa 30 reais):

```json
{"id":1,"valorTotal":45.00,"ingressos":[{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.00},{"id":2,"sessaoId":1,"pedidoId":1,"tipo":"MEIA","valor":15.00}]}
```

## Paginação, ordenação e filtros

Todos os GET de coleção aceitam `page` (começa em 0), `size` (padrão 20, máximo 200) e `sort=campo,asc` ou `sort=campo,desc`. O padrão é ID crescente; o ID também desempata ordenações. Pode-se repetir `sort` para ordenar por vários campos. Campos de ordenação fora da lista abaixo retornam 400.

| Rota | Filtros opcionais combináveis (AND) | Campos de ordenação |
|---|---|---|
| `/filmes` | `titulo` (contém, sem distinguir maiúsculas/minúsculas), `duracaoMinutos` (exato) | `id`, `titulo`, `duracaoMinutos` |
| `/salas` | `nome` (contém, sem distinguir maiúsculas/minúsculas), `capacidade` (exato) | `id`, `nome`, `capacidade` |
| `/sessoes` | `filmeId`, `salaId`, `inicioDe`, `inicioAte` | `id`, `inicio`, `precoInteira` |
| `/pedidos` | `sessaoId`, `dataDe`, `dataAte` (data da compra) | `id`, `dataHora`, `valorTotal` |
| `/ingressos` | `sessaoId`, `pedidoId`, `tipo` | `id`, `tipo`, `valor` |

Os limites de data são inclusivos; os filtros textuais são combinados com os demais por AND; o inicial não pode ser posterior ao final. Filtros sem correspondência retornam página vazia (200). O Spring ajusta a paginação conforme seus limites configurados.

Exemplo: `GET /filmes?titulo=interestelar&page=0&size=5&sort=titulo,asc`

```json
{
  "content": [{"id":1,"titulo":"Interestelar","duracaoMinutos":169}],
  "number": 0,
  "size": 5,
  "totalElements": 1,
  "totalPages": 1,
  "first": true,
  "last": true
}
```

**Mudança de contrato:** as listagens que antes retornavam um array agora retornam esse objeto; consumidores devem ler `content`. Consultas individuais e respostas de cadastro mantêm seus formatos.

## Estatísticas assíncronas da sessão

`GET /sessoes/{id}/estatisticas` (sem corpo de entrada) consulta a projeção persistida pelo consumer do RabbitMQ. Não é uma listagem paginada, não consulta o broker e não recalcula os ingressos diretamente. Resposta HTTP 200 com `SessaoEstatisticasResponse` para qualquer sessão existente, inclusive quando ainda não foi processada. ID inexistente retorna 404 (`ErroDTO`); ID não numérico retorna 400.

Exemplo ilustrativo de resposta atualizada:

```json
{
  "sessaoId": 1,
  "status": "ATUALIZADA",
  "capacidade": 100,
  "ingressosVendidos": 65,
  "ingressosInteira": 40,
  "ingressosMeia": 25,
  "ingressosDisponiveis": 35,
  "percentualOcupacao": 65.00,
  "receitaTotal": 1575.00,
  "atualizadoEm": "2026-11-30T03:00:00Z"
}
```

- `PENDENTE`: não existe projeção. Todos os campos exceto `sessaoId` e `status` são `null` (não representam zero).
- `DESATUALIZADA`: existe projeção, mas ao menos um evento dessa sessão está sem recibo em `evento_processado`. Os números e a data são os do último processamento, não necessariamente os atuais.
- `ATUALIZADA`: existe projeção e não há eventos sem recibo para a sessão no snapshot da consulta.

O estado é conservador: mesmo se uma atualização já refletir outros eventos ainda sem recibo, a projeção permanece `DESATUALIZADA` até todos serem processados. Mensagens na DLQ também podem manter esse estado até intervenção. `atualizadoEm` é o instante da última projeção (ISO 8601 UTC). A disponibilidade é capacidade menos ingressos vendidos; o percentual é vendidos × 100 / capacidade, arredondado a duas casas com HALF_UP. A receita é a soma persistida dos ingressos atuais, não um relatório de pagamentos reais.

Exemplo de primeira projeção ainda pendente (200):

```json
{
  "sessaoId": 1,
  "status": "PENDENTE",
  "capacidade": null,
  "ingressosVendidos": null,
  "ingressosInteira": null,
  "ingressosMeia": null,
  "ingressosDisponiveis": null,
  "percentualOcupacao": null,
  "receitaTotal": null,
  "atualizadoEm": null
}
```

A aplicação prática é processamento assíncrono de eventos, com consistência eventual e sem garantia de latência fixa. A rota é somente leitura: não publica eventos nem altera a projeção. Ela funciona com o broker indisponível se o PostgreSQL estiver acessível. Não use a projeção como autorização para vender ingressos; as regras do domínio continuam consultando os dados transacionais.

## Integridade nas alterações

- R1: a cota de meia é a parte inteira de 40% da capacidade. A lotação total também é verificada.
- R2: não pode haver sobreposição na mesma sala, considerando a duração do filme e os 20 minutos de intervalo. A edição ignora a própria sessão.
- R3: cada pedido permanece com 1 a 6 ingressos da mesma sessão.
- Filme: título pode mudar; duração e exclusão são bloqueadas se houver sessões vinculadas.
- Sala: nome pode mudar; capacidade e exclusão são bloqueadas se houver sessões vinculadas.
- Sessão: alterações efetivas e exclusão são bloqueadas se houver ingressos emitidos.
- Pedido: PUT substitui os ingressos (novos IDs) de forma atômica, preservando ID e data do pedido. DELETE cancela todos os ingressos e depois o pedido. Ambos só podem mexer em compras de sessões ainda não iniciadas; o novo destino também precisa ser futuro.
- Ingresso: POST adiciona ao pedido existente, PUT altera seu tipo (recalculando o valor), DELETE remove um item, desde que não seja o último. Para cancelar o último, exclua o pedido. Alterações só são aceitas antes do início da sessão.
- O total é recalculado a partir dos ingressos persistidos. Se uma alteração falhar, toda a transação é revertida.
- As escritas passam por um lock transacional do PostgreSQL (`EscritaCinema`) para impedir condições de corrida entre vendas, alterações e exclusões; a leitura não adquire esse lock. É uma escolha conservadora para o porte do projeto, com menor paralelismo de escrita.

## Erros HTTP

- `400`: validação de DTO, JSON/parâmetro inválido, R1/R2/R3, lotação, sessão já iniciada, intervalo de filtro ou ordenação inválida.
- `404`: recurso ou referência inexistente (ID).
- `409`: alterações/exclusões incompatíveis com vínculos existentes, remoção do último ingresso diretamente ou violação de integridade.

Exemplo ilustrativo (`DELETE /filmes/1` com sessões vinculadas):

```json
{"status":409,"erro":"Conflict","mensagem":"Existem sessões vinculadas a este recurso.","caminho":"/filmes/1","timestamp":"2026-11-29T22:00:00","campos":[]}
```

Para as exceções tratadas, o `ApiExceptionHandler` usa `ErroDTO` (`status`, `erro`, `mensagem`, `caminho`, `timestamp`, `campos`). A lista `campos` contém objetos `{campo, mensagem}` para falhas de Bean Validation e é vazia nos demais erros tratados. Erros do framework não abrangidos pelo handler podem ter outro formato. Veja os exemplos de 400, 404 e 409 no [README](../README.md#7-erros-http).
