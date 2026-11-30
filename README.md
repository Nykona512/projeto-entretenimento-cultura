# Sistema de Ingressos de Cinema

API REST para gerenciar filmes, salas, sessões e compras de ingressos de cinema. O sistema permite organizar a programação e vender ingressos inteiros ou meia-entrada, aplicando regras de negócio no servidor.

Projeto Final da disciplina de Backend (Engenharia de Software, SATC). **N3 em desenvolvimento: carta C5 — Arca, CRUD, carta secreta e consulta de estatísticas, sobre a base da Etapa 1.**

## Índice

- [Integrantes](#integrantes)
- [O problema](#o-problema)
- [Tecnologias](#tecnologias)
- [Arquitetura](#arquitetura)
- [Entidades](#entidades)
- [Rotas](#rotas)
- [Como executar](#como-executar)
- [Carta C5 — Arca](#carta-c5--arca)
- [Carta secreta — Mensageiro Interestelar](#carta-secreta--mensageiro-interestelar)
- [Situação do projeto](#situação-do-projeto)
- [Documentação](#documentação)

## Integrantes

| Nome | GitHub |
|---|---|
| Lucas Raupp Ferreira | [@Nykona512](https://github.com/Nykona512) |
| João Victor | [@Santx](https://github.com/santx2767-crypto) |
| Victor Valentim Brignoli | [@Victor Valentim Brignoli](https://github.com/VictorBrignoli) |

## O problema

**Tema sorteado:** 7 — Entretenimento e Cultura

Cinemas precisam organizar seus filmes, salas, horários de exibição e vendas de ingressos. Sem verificações centralizadas, podem ocorrer sessões com horários conflitantes, compras acima do limite definido e vendas de meia-entrada além da cota permitida. A API permite cadastrar a programação e registrar compras, aplicando automaticamente essas regras para manter os dados consistentes.

**Quem usa o sistema:**

| Quem | O que faz no sistema |
|---|---|
| Administrador ou atendente do cinema | Cadastra filmes, salas e sessões; consulta a programação e acompanha as compras. |
| Cliente | Consulta filmes e sessões disponíveis e solicita a compra de ingressos. |

**Regras de negócio.** As regras são verificadas na camada Service, e não apenas por validações de formato dos DTOs.

| # | Regra | Onde está no código | Rota que usa |
|---|---|---|---|
| R1 | No máximo 40% da capacidade de ingressos de uma sessão podem ser vendidos como meia-entrada. O servidor calcula o valor da meia como 50% do preço da inteira, sem receber o preço do cliente. | `IngressoService.emitir()`, `validarCotaMeia()`, `update()` | `POST/PUT /pedidos`, `POST/PUT /ingressos` (PUT por ID) |
| R2 | Sessões da mesma sala não podem ter horários sobrepostos; o intervalo ocupado considera o início, a duração do filme e 20 minutos adicionais de limpeza. | `SessaoService.validarHorario()` | `POST /sessoes`, `PUT /sessoes/{id}` |
| R3 | Cada pedido pode conter no máximo 6 ingressos. | `IngressoService.validarQuantidade()` (usado também por `PedidoService`) | `POST /pedidos`, `PUT /pedidos/{id}`, `POST /ingressos` |

**Fora do escopo:** pagamentos reais, reserva de poltronas numeradas, autenticação de usuários, integração com sistemas externos de bilheteria e emissão de notas fiscais. A comprovação de elegibilidade legal à meia-entrada não é automatizada nesta etapa.

## Tecnologias

| O quê | Qual |
|---|---|
| Linguagem | Java 21 |
| Framework | Spring Boot 3.5.16 (Web, Validation, Data JPA) |
| Banco de dados | PostgreSQL 16 em Docker |
| Infraestrutura | Docker multi-stage e Docker Compose |
| Mensageria | RabbitMQ 4.2 e Spring AMQP (Outbox, producer e consumer) |
| Migrations | Flyway |
| Documentação da API | springdoc-openapi (Swagger UI) |

## Arquitetura

A API é organizada em camadas. Uma requisição entra pelo Controller, passa pelo Service, que aplica as regras de negócio, e chega ao banco pelo Repository; a resposta faz o caminho de volta. Nesta implementação, os DTOs de entrada são recebidos nos Controllers; a conversão necessária é feita nos Services e nos próprios DTOs de resposta. Os Mappers convertem entidades em DTOs de resposta.

**Mapa da estrutura.** Situação dos arquivos presentes no código:

| Entidade | Migration | Model | Repository | DTOs | Mapper | Service | Controller |
|---|---|---|---|---|---|---|---|
| Filme | `V1__criar_tabelas.sql`, pronta | `Filme`, pronto | `FilmeRepository`, pronto | `FilmeRequest`, `FilmeResponse`, prontos | `FilmeMapper`, implementado | `FilmeService`, implementado | `FilmeController`, implementado |
| Sala | `V1__criar_tabelas.sql`, pronta | `Sala`, pronta | `SalaRepository`, pronto | `SalaRequest`, `SalaResponse`, prontos | `SalaMapper`, implementado | `SalaService`, implementado | `SalaController`, implementado |
| Sessao | `V1__criar_tabelas.sql`, pronta | `Sessao`, pronta | `SessaoRepository`, pronto | `SessaoRequest`, `SessaoResponse`, prontos | `SessaoMapper`, implementado | `SessaoService`, implementado | `SessaoController`, implementado |
| Pedido | `V1__criar_tabelas.sql`, pronta | `Pedido`, pronto | `PedidoRepository`, pronto | `PedidoRequest`, `PedidoResponse`, prontos | `PedidoMapper`, implementado | `PedidoService`, implementado | `PedidoController`, implementado |
| Ingresso | `V1__criar_tabelas.sql`, pronta | `Ingresso`, pronto | `IngressoRepository`, pronto | `IngressoRequest`, `ItemIngressoRequest`, `IngressoResponse`, prontos | `IngressoMapper`, implementado | `IngressoService`, implementado | `IngressoController`, CRUD implementado |

## Entidades

| Entidade | O que representa | Como se relaciona |
|---|---|---|
| Filme | Filme exibido no cinema, com título e duração em minutos | Pode aparecer em várias sessões. |
| Sala | Sala de cinema com nome e capacidade de ingressos | Pode receber várias sessões, desde que não haja conflito de horários. |
| Sessao | Exibição de um filme em uma sala, com horário de início e preço da inteira | Pertence a um filme e a uma sala; possui ingressos vendidos. |
| Pedido | Compra que agrupa ingressos e registra o valor total | Contém de 1 a 6 ingressos. |
| Ingresso | Unidade comprada, inteira ou meia, com preço calculado | Pertence a um pedido e a uma sessão. |

Atributos, tipos e o diagrama das tabelas estão em [docs/modelo-de-dominio.md](docs/modelo-de-dominio.md).

## Rotas

### CRUD e consultas paginadas

Cada recurso oferece POST (201), GET de coleção (200), GET por ID (200), PUT por ID (200) e DELETE por ID (204).

| Recurso | POST e PUT | Filtros de listagem |
|---|---|---|
| `/filmes` | Cadastrar/editar filme | `titulo`, `duracaoMinutos` |
| `/salas` | Cadastrar/editar sala | `nome`, `capacidade` |
| `/sessoes` | Cadastrar/editar sessão, verificando R2 | `filmeId`, `salaId`, `inicioDe`, `inicioAte` |
| `/pedidos` | Comprar/substituir ingressos de uma sessão, respeitando R1 e R3 | `sessaoId`, `dataDe`, `dataAte` |
| `/ingressos` | Adicionar ao pedido existente/alterar tipo, respeitando R1 e R3 | `sessaoId`, `pedidoId`, `tipo` |

Todos os GET de coleção aceitam `page`, `size` e `sort` (ex.: `/filmes?titulo=Interestelar&page=0&size=5&sort=titulo,asc`). O resultado é um objeto paginado com `content`, `number`, `size`, `totalElements`, `totalPages`, `first` e `last`, e não mais um array simples.

As operações de escrita preservam a lotação, a cota de meia-entrada, o intervalo de 20 minutos entre sessões e o limite de seis ingressos. Não é possível excluir um filme/sala que possua sessões, nem alterar/excluir uma sessão com ingressos. O cancelamento de um pedido remove seus ingressos atomicamente; um ingresso individual não pode ser removido se for o último. Consulte o contrato da API para as condições e exemplos completos.

Exemplo de requisição:

```http
POST /filmes
Content-Type: application/json

{
  "titulo": "Interestelar",
  "duracaoMinutos": 169
}
```

Resposta, `201 Created` (exemplo, considerando o primeiro ID gerado):

```json
{
  "id": 1,
  "titulo": "Interestelar",
  "duracaoMinutos": 169
}
```

### Estatísticas de sessão

`GET /sessoes/{id}/estatisticas` retorna a última projeção gravada pelo consumer, com quantidades, receita, ocupação e instante da atualização. HTTP 200 para sessão existente; 404 para inexistente.

| Status da projeção | Significado |
|---|---|
| `PENDENTE` | Ainda não existe projeção; valores numéricos e `atualizadoEm` são nulos. |
| `DESATUALIZADA` | Existe projeção, mas ao menos um evento da sessão ainda não tem recibo de processamento. |
| `ATUALIZADA` | Existe projeção e todos os eventos registrados para a sessão têm recibo. |

O status é avaliado no snapshot da consulta ao PostgreSQL. Não é um indicador de saúde do RabbitMQ; uma projeção pode estar atualizada mesmo com o broker desligado, desde que não haja novos eventos. A consulta não recalcula as vendas nem autoriza compras. Veja o [contrato da API](docs/contrato-da-api.md#estatísticas-assíncronas-da-sessão) para um exemplo JSON.

### Erros

Todo erro tratado pela API segue o mesmo formato. Este é o `400` devolvido quando a regra R3 é violada (exemplo ilustrativo):

```json
{
  "status": 400,
  "erro": "Bad Request",
  "mensagem": "R3: O limite máximo permitido é de 6 ingressos por pedido.",
  "caminho": "/pedidos",
  "timestamp": "2026-10-14T15:30:00",
  "campos": []
}
```

Um campo inválido também devolve `400`, com a lista `campos` identificando o problema. Um ID inexistente devolve `404`. Um conflito com vínculos ou estado do recurso devolve `409`.

### Limitações e próximos passos

A mensageria da carta secreta já registra eventos em Outbox, publica no RabbitMQ e recalcula uma projeção persistida de estatísticas. A rota pública `GET /sessoes/{id}/estatisticas` disponibiliza a projeção persistida com indicação explícita de seu estado. Pagamentos reais, escolha de poltronas e autenticação estão fora do escopo. A escrita é serializada por um lock transacional do PostgreSQL para simplificar a garantia das regras de negócio; isso limita o paralelismo de escrita, mas não bloqueia as consultas comuns.

O contrato completo, com todas as rotas, os DTOs e exemplos, está em [docs/contrato-da-api.md](docs/contrato-da-api.md).

## Como executar

### Execução completa com Docker (recomendada)

Pré-requisitos: Docker com Compose v2 (por exemplo, Docker Desktop aberto), acesso à internet para a primeira build e Git para clonar o repositório. Não é necessário instalar Java ou Maven no computador para este modo.

```bash
git clone https://github.com/Nykona512/projeto-entretenimento-cultura.git
cd projeto-entretenimento-cultura
docker compose up
```

O Compose constrói a imagem da API quando necessário, inicia PostgreSQL e RabbitMQ, e aguarda apenas o healthcheck do PostgreSQL antes de iniciar a API. A API se conecta a `postgres:5432` na rede interna, e o Flyway aplica as migrations automaticamente. Aguarde o log `Started Application` antes de acessar as rotas. Após alterações no código ou Dockerfile, execute `docker compose up --build` para reconstruir a imagem.

| Endereço | O que é |
|---|---|
| <http://localhost:8080/swagger-ui.html> | Swagger UI: rotas com **Try it out** para enviar requisições |
| <http://localhost:8080/v3/api-docs> | Contrato OpenAPI em JSON |
| <http://localhost:15672> | Painel do RabbitMQ (usuário `cinema`, senha `cinema-local`) |

Para testar as rotas, use o Swagger UI ou o **Postman**. No Postman: **Import** → **Link** → `http://localhost:8080/v3/api-docs`.

Comandos úteis (em outro terminal na raiz do projeto):

```bash
docker compose config       # valida a configuração do Compose
docker compose ps           # verifica o estado dos containers
docker compose logs -f api  # acompanha os logs da API
docker compose down         # para e remove containers; preserva o volume do banco
```

**Atenção:** `docker compose down -v` apaga os dados armazenados nos volumes do PostgreSQL e do RabbitMQ. Não use esse comando apenas para reiniciar o sistema.

### Execução da API pelo Maven (alternativa para desenvolvimento)

Requer JDK 21 no computador. Se a API em Docker estiver em execução, pare-a primeiro para liberar a porta 8080.

```bash
docker compose stop api
docker compose up -d postgres rabbitmq
./mvnw spring-boot:run
```

No Windows, use `.\mvnw.cmd spring-boot:run` no lugar do último comando. O `application.properties` mantém a conexão padrão `localhost:5437`, publicada pelo Compose. Os dois modos usam o mesmo banco e volume. Para voltar ao modo Docker, encerre a execução pelo Maven antes de iniciar os containers.

## Carta C5 — Arca

O `Dockerfile` utiliza duas etapas: Maven 3.9.12 com JDK 21 gera o JAR executável, e Eclipse Temurin JRE 21 executa o JAR sem ferramentas de compilação e sem privilégios de root. O Compose reúne os serviços `api`, `postgres` e `rabbitmq`, com healthchecks, rede interna e volumes persistentes separados. As variáveis `SPRING_DATASOURCE_*` sobrescrevem as propriedades locais do Spring Boot quando a API roda no container.

As portas 8080 (API), 5437 (PostgreSQL), 5672 (AMQP) e 15672 (painel RabbitMQ) são publicadas apenas na interface local. As credenciais são locais, não de produção.

A configuração da C5 está implementada e o grupo confirmou o funcionamento da versão anterior e dos testes de CRUD da etapa 3. Reconstrua a imagem e valide novamente após as mudanças desta etapa.

## Carta secreta — Mensageiro Interestelar

**Aplicação prática:** processamento assíncrono de eventos de compra, alteração e cancelamento para manter estatísticas de venda e ocupação de sessões. A etapa 5 implementa a publicação e o consumo reais; a etapa 6 disponibiliza a consulta REST da projeção, sem depender da disponibilidade do RabbitMQ.

A configuração `RabbitMqConfig` declara a exchange direta `cinema.eventos`, a fila durável `cinema.sessoes.estatisticas` e seu binding com a chave `sessao.estatisticas.atualizar`. Há também um destino durável de mensagens rejeitadas (`cinema.eventos.erros` → `cinema.sessoes.estatisticas.erros`). O `InicializadorRabbitMq` declara a topologia em segundo plano, verifica as filas periodicamente e tenta restabelecer a conexão em caso de falha. A API depende apenas do PostgreSQL para iniciar, não do RabbitMQ. O inicializador também inicia o listener em segundo plano. O producer usa publisher confirms e returns para marcar a publicação somente após ACK sem retorno.

### Fluxo da etapa 5

1. A transação de escrita da API registra a operação de negócio e um evento por sessão afetada em `evento_outbox` (migration V2). Rollback cancela ambos.
2. `EventoProducer` busca eventos confirmados pelo banco (já commitados), publica JSON persistente via AMQP e aguarda a confirmação do broker fora da requisição HTTP. Em caso de falha, agenda nova tentativa.
3. `EventoConsumer` recebe a mensagem em thread própria. `ProcessamentoEvento` recalcula a projeção `sessao_estatisticas` e grava o recibo `evento_processado` na mesma transação. ACK é automático após o retorno bem-sucedido do método. Duplicatas são ignoradas pelo ID do evento.
4. Mensagens com falhas persistentes vão para a DLQ depois das tentativas configuradas. O reenvio da DLQ exige intervenção manual; não há garantia de entrega exatamente uma vez. Os registros do Outbox e os recibos são mantidos para auditoria, sem política automática de retenção nesta versão acadêmica.

O banco continua sendo a fonte de verdade das regras de negócio. A projeção pode ficar desatualizada durante falhas do broker; ela nunca autoriza compras. Não há dependência obrigatória do RabbitMQ para receber requisições. A migration V2 inicializa eventos para sessões existentes e não altera a V1.

Para validar, siga [docs/testes-etapa5.md](docs/testes-etapa5.md) e [docs/testes-etapa6.md](docs/testes-etapa6.md).

## Situação do projeto

| Parte | Situação |
|---|---|
| Desenho | Definido: problema e três regras neste README, modelo de domínio e contrato da API na pasta `docs/`. |
| Estrutura | Cinco entidades persistidas por `V1__criar_tabelas.sql`, com relacionamentos `@OneToMany` e `@ManyToOne`, Services, DTOs, Mappers e Controllers. |
| API e regras | 26 operações REST implementadas (25 de CRUD e uma consulta de estatísticas), com CRUD, paginação, ordenação, filtros e validações de integridade. Os testes funcionais da etapa 3 passaram no ambiente do grupo; o grupo confirmou o funcionamento da etapa 4 em seus testes. O grupo confirmou o funcionamento da etapa 5 após corrigir a importação do listener. O grupo relatou funcionamento da etapa 6 nos testes realizados; a validação integrada final permanece pendente. |

**Pendências da N3:** executar a validação integrada da etapa 7, conferir o repositório público em ambiente limpo e concluir documentação e apresentação.

## Testes de regressão

Para a validação integrada da N3, com os três containers ativos, execute `python scripts/testar_etapa7.py --recriar`. O script verifica o contrato OpenAPI, migrations, executa as etapas 3–6 em sequência e testa casos de limite e persistência após recriar os containers. Ele interrompe os serviços durante alguns testes; use somente em desenvolvimento. Não remove volumes. Veja [docs/testes-etapa7.md](docs/testes-etapa7.md) para a execução em ambiente limpo e a matriz de requisitos.

Com a API em execução (`docker compose up --build`), execute `python scripts/testar_etapa3.py` (Python 3.10+; no Windows também pode usar `py scripts/testar_etapa3.py`). O script usa apenas a biblioteca padrão, cria registros de teste com nomes únicos, verifica CRUD, filtros, regras, rollback e concorrência, e tenta limpar seus próprios registros no final. Use preferencialmente um banco de desenvolvimento, não dados reais. Consulte [docs/testes-etapa3.md](docs/testes-etapa3.md) para o roteiro e as limitações.

## Documentação

| Documento | O que tem |
|---|---|
| [Modelo de domínio](docs/modelo-de-dominio.md) | Entidades, relacionamentos, diagrama das tabelas, migrations |
| [Contrato da API](docs/contrato-da-api.md) | Todas as rotas, os DTOs, exemplos de JSON e erros |
| [Autoavaliação](docs/autoavaliacao.md) | Critérios de revisão do código para o grupo preencher e conferir |
| [Plano da Carta](docs/plano-da-carta.md) | Planejamento da C5 e da carta secreta |
| [Testes da etapa 3](docs/testes-etapa3.md) | Roteiro de validação do CRUD e das regras |
| [Testes da etapa 4](docs/testes-etapa4.md) | Topologia RabbitMQ, disponibilidade da API e recuperação do broker |
| [Testes da etapa 5](docs/testes-etapa5.md) | Outbox, producer, consumer, indisponibilidade, reentrega e projeção |
| [Testes da etapa 6](docs/testes-etapa6.md) | Consulta pública, estados da projeção e recuperação do broker |
| [Validação final da etapa 7](docs/testes-etapa7.md) | Matriz de requisitos N3, testes integrados e procedimento de ambiente limpo |
