# Sistema de Ingressos de Cinema

Projeto Final (N3) da disciplina de Backend — Engenharia de Software, SATC, 2026.2. Professor: Daniel Plácido.

## 1. Descrição e integrantes

API REST para cadastrar filmes, salas e sessões de cinema, registrar compras de ingressos e acompanhar a ocupação e a receita das sessões. Evolui o projeto da Etapa 1 (N2), preservando suas regras de negócio e acrescentando CRUD completo, consultas paginadas, containerização e mensageria assíncrona.

| Integrante | GitHub |
|---|---|
| Lucas Raupp Ferreira | [@Nykona512](https://github.com/Nykona512) |
| João Victor | [@santx2767-crypto](https://github.com/santx2767-crypto) |
| Victor Valentim Brignoli | [@VictorBrignoli](https://github.com/VictorBrignoli) |

**Índice:** [Problema](#2-problema-e-aplicação-prática) · [Tecnologias](#3-tecnologias) · [Limitações](#4-limitações) · [Entidades](#5-entidades-e-arquitetura) · [Rotas](#6-rotas-da-api) · [Erros](#7-erros-http) · [Execução](#8-como-executar) · [Cartas](#9-cartas-desafio) · [Documentação](#10-documentação-e-validação).

## 2. Problema e aplicação prática

**Tema sorteado:** 7 — Entretenimento e Cultura.

A programação de um cinema precisa conciliar horários, capacidade das salas e vendas. Sem controles centralizados, podem ocorrer sessões sobrepostas, vendas acima da lotação e cobranças inconsistentes. A API permite ao administrador ou atendente cadastrar a programação e acompanhar as vendas; o cliente pode consultar sessões e solicitar compras. Esses são papéis conceituais, não perfis autenticados.

| Regra | Comportamento | Evidência no código |
|---|---|---|
| R1 — Meia-entrada | No máximo a parte inteira de 40% da capacidade da sessão pode ser vendida como meia-entrada. O servidor calcula 50% do preço da inteira, com duas casas decimais e arredondamento HALF_UP. | `IngressoService` (`validarCotaMeia`, `calcularValor`) |
| R2 — Horários | Sessões de uma mesma sala não podem ocupar intervalos sobrepostos. O intervalo inclui duração do filme e 20 minutos para limpeza. | `SessaoService.validarHorario` |
| R3 — Pedido | Uma compra deve conter de 1 a 6 ingressos, todos da mesma sessão. | `IngressoService.validarQuantidade`, `PedidoService` |

A lotação total também é validada. Compras e alterações de ingressos só são aceitas antes do início da sessão. O preço e o total do pedido são calculados pelo servidor. Operações de escrita e seus eventos são transacionais: uma falha não deixa ingressos ou eventos parciais.

**Aplicação prática escolhida: Processamento em Tempo Real.** A API registra eventos quando operações alteram as estatísticas de uma sessão. O RabbitMQ entrega esses eventos a um consumidor assíncrono que recalcula ocupação, quantidade por tipo e receita a partir dos ingressos persistidos. `GET /sessoes/{id}/estatisticas` permite acompanhar a projeção resultante, inclusive durante indisponibilidade do broker. Não é tempo real estrito: não existe garantia de latência fixa. As cinco entidades de negócio são as mesmas da Etapa 1.

## 3. Tecnologias

| Tecnologia | Finalidade |
|---|---|
| Java 21, Maven 3.9.12 | Linguagem e build (Maven Wrapper incluído) |
| Spring Boot 3.5.16, Spring MVC | API REST e injeção de dependências |
| Spring Data JPA, Hibernate, Bean Validation | Persistência, relacionamentos, paginação e validação |
| PostgreSQL 16, Flyway | Banco relacional e migrations versionadas |
| Docker, Docker Compose | Build multi-stage, rede e serviços locais (C5) |
| RabbitMQ 4.2, Spring AMQP | Broker, publicação e consumo assíncronos (C★) |
| JdbcTemplate, Jackson | Tabelas técnicas da mensageria e serialização JSON |
| springdoc-openapi 2.9.1 | Contrato OpenAPI e Swagger UI |
| Python 3.10+ (opcional) | Scripts de teste HTTP e integração, sem dependências externas |

## 4. Limitações

- Escopo acadêmico local: sem autenticação/autorização, pagamentos reais, integração fiscal, poltronas numeradas, frontend ou deploy em produção. Não há verificação documental da elegibilidade à meia-entrada; a cota é uma regra do projeto, não uma validação de conformidade jurídica.
- A API depende do PostgreSQL. A falha do RabbitMQ não impede compras válidas, mas pode atrasar as estatísticas. A projeção não autoriza vendas.
- Broker de nó único, sem garantia de alta disponibilidade, entrega exatamente uma vez ou latência máxima. Falhas persistentes no consumo podem levar mensagens à DLQ; o reprocessamento é manual. Eventos e recibos não têm política automática de retenção.
- Um lock transacional compartilhado serializa escritas do domínio e do consumidor para preservar integridade; privilegia consistência em detrimento do paralelismo. Os benchmarks locais mostram contenção recorrente e crescimento de latência em concorrência elevada; não estabelecem capacidade sustentável de produção.
- Credenciais e portas são locais de desenvolvimento. As datas do domínio usam `LocalDateTime`, sem fuso explícito; `atualizadoEm` das estatísticas é um instante UTC.
- A suíte automatizada é de integração HTTP/Docker, não de testes unitários JUnit; não pretende comprovar a carta C2.

## 5. Entidades e arquitetura

| Entidade JPA | Atributos principais | Relacionamentos |
|---|---|---|
| `Filme` | `id`, `titulo`, `duracaoMinutos` | 1:N com Sessao |
| `Sala` | `id`, `nome`, `capacidade` | 1:N com Sessao |
| `Sessao` | `id`, `filme`, `sala`, `inicio`, `precoInteira` | N:1 com Filme e Sala; 1:N com Ingresso |
| `Pedido` | `id`, `dataHora`, `valorTotal` | 1:N com Ingresso (1 a 6 na regra de negócio) |
| `Ingresso` | `id`, `sessao`, `pedido`, `tipo`, `valor` | N:1 com Sessao e Pedido; tipo `INTEIRA` ou `MEIA` |

```mermaid
erDiagram
    FILME ||--o{ SESSAO : possui
    SALA ||--o{ SESSAO : recebe
    SESSAO ||--o{ INGRESSO : emite
    PEDIDO ||--|{ INGRESSO : contem
```

As chaves estrangeiras ficam no lado `@ManyToOne`; as quatro coleções inversas usam `@OneToMany(mappedBy = ...)`. A migration V1 contém as cinco tabelas do domínio. A V2 adiciona `evento_outbox`, `evento_processado` e `sessao_estatisticas`, que são estruturas técnicas acessadas por JdbcTemplate, não novas entidades JPA de negócio. Veja o [modelo completo](docs/modelo-de-dominio.md).

```mermaid
flowchart LR
    C["Cliente HTTP"] --> CT["Controller"]
    CT --> S["Service"]
    S --> R["Repository"]
    R --> DB[("PostgreSQL")]
```

O diagrama representa o caminho principal da requisição HTTP; a resposta retorna pelas mesmas camadas. Os Controllers recebem DTOs e delegam aos Services, que validam e coordenam transações. Repositories acessam o banco; Mappers convertem entidades em DTOs de resposta quando aplicável. Nas escritas que afetam estatísticas, o Service também registra eventos no Outbox dentro da mesma transação, sem depender do RabbitMQ. `ApiExceptionHandler` centraliza os erros tratados. Os pacotes estão em `src/main/java/api/` (`controller`, `service`, `repository`, `model`, `dto`, `mapper`, `config`, `mensageria`). O [diagrama de arquitetura](docs/arquitetura.md) detalha a infraestrutura e o fluxo de eventos.

## 6. Rotas da API

Base: `http://localhost:8080`. Swagger UI: `/swagger-ui.html`; OpenAPI JSON: `/v3/api-docs`. Todas as cinco entidades oferecem CRUD (25 operações), além da consulta de estatísticas (1 operação). Nenhuma resposta expõe diretamente uma entidade JPA.

### Paginação, ordenação e filtros

Listagens aceitam `page` (inicia em 0), `size` (padrão 20, máximo 200) e `sort=campo,asc` ou `sort=campo,desc` (padrão `id,asc`; ID como desempate quando não informado). Filtros são opcionais e combináveis. Os campos de ordenação permitidos estão abaixo; ordenação fora da lista gera 400.

| Recurso | Filtros | Ordenação |
|---|---|---|
| `/filmes` | `titulo` (contém, sem distinguir maiúsculas/minúsculas), `duracaoMinutos` | `id`, `titulo`, `duracaoMinutos` |
| `/salas` | `nome` (contém, sem distinguir maiúsculas/minúsculas), `capacidade` | `id`, `nome`, `capacidade` |
| `/sessoes` | `filmeId`, `salaId`, `inicioDe`, `inicioAte` | `id`, `inicio`, `precoInteira` |
| `/pedidos` | `sessaoId`, `dataDe`, `dataAte` | `id`, `dataHora`, `valorTotal` |
| `/ingressos` | `sessaoId`, `pedidoId`, `tipo` | `id`, `tipo`, `valor` |

Datas de filtro são inclusivas, em ISO 8601 local (`yyyy-MM-ddTHH:mm:ss`). Intervalo invertido retorna 400. Listagens retornam um objeto paginado (use `content`, não um array na raiz); sem resultados, `content` é vazio.

### Exemplos de requisição e resposta das 26 operações

Cada linha é um **exemplo independente**, não um roteiro sequencial. Substitua os IDs pelos gerados na sua base e as datas por horários futuros livres quando necessário. Os exemplos de listagem pressupõem que apenas um registro satisfaz o filtro. Para POST e PUT, envie `Content-Type: application/json`. GET e DELETE não exigem corpo. A data de exemplo da sessão é ilustrativa.

#### Filmes

| Requisição e finalidade | Corpo JSON enviado | Resposta de sucesso (exemplo) |
|---|---|---|
| `POST /filmes` — Cadastrar filme | `{"titulo":"Interestelar","duracaoMinutos":169}` | **201** — `{"id":1,"titulo":"Interestelar","duracaoMinutos":169}` |
| `GET /filmes?titulo=interestelar&page=0&size=5&sort=id,asc` — Listar e filtrar | Sem corpo | **200** — `{"content":[{"id":1,"titulo":"Interestelar","duracaoMinutos":169}],"number":0,"size":5,"totalElements":1,"totalPages":1,"first":true,"last":true}` |
| `GET /filmes/1` — Consultar por ID | Sem corpo | **200** — `{"id":1,"titulo":"Interestelar","duracaoMinutos":169}` |
| `PUT /filmes/1` — Editar filme (duração bloqueada se houver sessões) | `{"titulo":"Interestelar (reexibição)","duracaoMinutos":169}` | **200** — `{"id":1,"titulo":"Interestelar (reexibição)","duracaoMinutos":169}` |
| `DELETE /filmes/1` — Excluir filme sem sessões | Sem corpo | **204** — Sem corpo |

#### Salas

| Requisição e finalidade | Corpo JSON enviado | Resposta de sucesso (exemplo) |
|---|---|---|
| `POST /salas` — Cadastrar sala | `{"nome":"Sala 1","capacidade":10}` | **201** — `{"id":1,"nome":"Sala 1","capacidade":10}` |
| `GET /salas?capacidade=10&page=0&size=5&sort=id,asc` — Listar e filtrar | Sem corpo | **200** — `{"content":[{"id":1,"nome":"Sala 1","capacidade":10}],"number":0,"size":5,"totalElements":1,"totalPages":1,"first":true,"last":true}` |
| `GET /salas/1` — Consultar por ID | Sem corpo | **200** — `{"id":1,"nome":"Sala 1","capacidade":10}` |
| `PUT /salas/1` — Editar sala (capacidade bloqueada se houver sessões) | `{"nome":"Sala Premium","capacidade":10}` | **200** — `{"id":1,"nome":"Sala Premium","capacidade":10}` |
| `DELETE /salas/1` — Excluir sala sem sessões | Sem corpo | **204** — Sem corpo |

#### Sessões

| Requisição e finalidade | Corpo JSON enviado | Resposta de sucesso (exemplo) |
|---|---|---|
| `POST /sessoes` — Cadastrar sessão, validando horários | `{"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.0}` | **201** — `{"id":1,"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.0}` |
| `GET /sessoes?salaId=1&page=0&size=5&sort=id,asc` — Listar e filtrar | Sem corpo | **200** — `{"content":[{"id":1,"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.0}],"number":0,"size":5,"totalElements":1,"totalPages":1,"first":true,"last":true}` |
| `GET /sessoes/1` — Consultar por ID | Sem corpo | **200** — `{"id":1,"filmeId":1,"salaId":1,"inicio":"2027-12-10T14:00:00","precoInteira":30.0}` |
| `PUT /sessoes/1` — Editar sessão sem ingressos, validando horários | `{"filmeId":1,"salaId":1,"inicio":"2027-12-10T15:00:00","precoInteira":30.0}` | **200** — `{"id":1,"filmeId":1,"salaId":1,"inicio":"2027-12-10T15:00:00","precoInteira":30.0}` |
| `DELETE /sessoes/1` — Excluir sessão sem ingressos | Sem corpo | **204** — Sem corpo |

#### Pedidos

| Requisição e finalidade | Corpo JSON enviado | Resposta de sucesso (exemplo) |
|---|---|---|
| `POST /pedidos` — Registrar compra | `{"sessaoId":1,"ingressos":[{"tipo":"INTEIRA"},{"tipo":"MEIA"}]}` | **201** — `{"id":1,"valorTotal":45.0,"ingressos":[{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0},{"id":2,"sessaoId":1,"pedidoId":1,"tipo":"MEIA","valor":15.0}]}` |
| `GET /pedidos?sessaoId=1&page=0&size=5&sort=id,asc` — Listar e filtrar | Sem corpo | **200** — `{"content":[{"id":1,"valorTotal":45.0,"ingressos":[{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0},{"id":2,"sessaoId":1,"pedidoId":1,"tipo":"MEIA","valor":15.0}]}],"number":0,"size":5,"totalElements":1,"totalPages":1,"first":true,"last":true}` |
| `GET /pedidos/1` — Consultar por ID | Sem corpo | **200** — `{"id":1,"valorTotal":45.0,"ingressos":[{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0},{"id":2,"sessaoId":1,"pedidoId":1,"tipo":"MEIA","valor":15.0}]}` |
| `PUT /pedidos/1` — Substituir os ingressos do pedido atomicamente | `{"sessaoId":1,"ingressos":[{"tipo":"INTEIRA"}]}` | **200** — `{"id":1,"valorTotal":30.0,"ingressos":[{"id":3,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0}]}` |
| `DELETE /pedidos/1` — Cancelar pedido e seus ingressos antes do início da sessão | Sem corpo | **204** — Sem corpo |

#### Ingressos

| Requisição e finalidade | Corpo JSON enviado | Resposta de sucesso (exemplo) |
|---|---|---|
| `POST /ingressos` — Adicionar ingresso a pedido existente | `{"pedidoId":1,"tipo":"INTEIRA"}` | **201** — `{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0}` |
| `GET /ingressos?pedidoId=1&tipo=INTEIRA&page=0&size=5&sort=id,asc` — Listar e filtrar | Sem corpo | **200** — `{"content":[{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0}],"number":0,"size":5,"totalElements":1,"totalPages":1,"first":true,"last":true}` |
| `GET /ingressos/1` — Consultar por ID | Sem corpo | **200** — `{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"INTEIRA","valor":30.0}` |
| `PUT /ingressos/1` — Alterar tipo e recalcular o total | `{"tipo":"MEIA"}` | **200** — `{"id":1,"sessaoId":1,"pedidoId":1,"tipo":"MEIA","valor":15.0}` |
| `DELETE /ingressos/1` — Excluir ingresso antes da sessão, mantendo ao menos um no pedido | Sem corpo | **204** — Sem corpo |

#### Estatísticas da sessão

`GET /sessoes/1/estatisticas` — sem corpo. **200 OK** (exemplo: sessão de 10 lugares, uma inteira de R$ 30,00 e uma meia de R$ 15,00):

```json
{
  "sessaoId": 1,
  "status": "ATUALIZADA",
  "capacidade": 10,
  "ingressosVendidos": 2,
  "ingressosInteira": 1,
  "ingressosMeia": 1,
  "ingressosDisponiveis": 8,
  "percentualOcupacao": 20.0,
  "receitaTotal": 45.0,
  "atualizadoEm": "2026-11-30T18:00:00Z"
}
```

| Estado | Significado |
|---|---|
| `PENDENTE` | Ainda não existe projeção; todos os campos de métricas e `atualizadoEm` são nulos. |
| `DESATUALIZADA` | Existe projeção, mas há evento sem recibo de processamento; valores são os do último cálculo. |
| `ATUALIZADA` | Existe projeção e não há evento sem recibo para a sessão no snapshot consultado. |

A ocupação é `ingressosVendidos × 100 / capacidade` (duas casas decimais, HALF_UP); a disponibilidade é capacidade menos vendidos. A receita soma os valores dos ingressos atuais. O estado não indica saúde do broker. A consulta lê somente o PostgreSQL e responde 200 para os três estados, ou 404 se a sessão não existir.

**Restrições das escritas:** duração de filme e capacidade de sala não podem mudar se existirem sessões vinculadas; filme/sala vinculados não podem ser excluídos. Sessões com ingressos não podem sofrer alterações efetivas ou exclusão. PUT de pedido substitui os ingressos, gerando novos IDs e preservando ID e data do pedido. Ingresso individual pertence ao pedido/sessão existentes e só pode ter seu tipo alterado. Para remover o último ingresso, cancele o pedido. Todas as alterações de compras dependem de sessão ainda não iniciada. Veja o [contrato detalhado](docs/contrato-da-api.md) para as restrições dos DTOs e detalhes de integridade.

## 7. Erros HTTP

O `ApiExceptionHandler` usa `ErroDTO` para as exceções que trata. `campos` contém objetos com `campo` e `mensagem` quando há erro de validação. Para outras falhas tratadas, a lista é vazia. Erros do framework fora desse tratador podem ter outro formato.

| HTTP | Motivo |
|---|---|
| 400 Bad Request | JSON/parâmetro inválido, Bean Validation, R1/R2/R3, lotação, sessão iniciada, intervalo ou ordenação inválida |
| 404 Not Found | Recurso ou referência inexistente |
| 409 Conflict | Vínculo impeditivo, remoção do último ingresso individual ou restrição de integridade |

**400 — regra R2 (POST /sessoes em horário conflitante).** Exemplo ilustrativo (timestamp e idioma das mensagens automáticas podem variar):

```json
{
  "status": 400,
  "erro": "Bad Request",
  "mensagem": "R2: O horário informado apresenta conflito com outra sessão nesta sala.",
  "caminho": "/sessoes",
  "timestamp": "2026-11-30T18:00:00",
  "campos": []
}
```

**400 — validação (POST /filmes com duração 0 e título válido).** Exemplo ilustrativo (timestamp e idioma das mensagens automáticas podem variar):

```json
{
  "status": 400,
  "erro": "Bad Request",
  "mensagem": "Dados inválidos: confira a lista de campos",
  "caminho": "/filmes",
  "timestamp": "2026-11-30T18:00:00",
  "campos": [
    {
      "campo": "duracaoMinutos",
      "mensagem": "must be greater than or equal to 1"
    }
  ]
}
```

**404 — filme inexistente (GET /filmes/999999).** Exemplo ilustrativo (timestamp e idioma das mensagens automáticas podem variar):

```json
{
  "status": 404,
  "erro": "Not Found",
  "mensagem": "Filme não encontrado: 999999",
  "caminho": "/filmes/999999",
  "timestamp": "2026-11-30T18:00:00",
  "campos": []
}
```

**409 — filme com sessões (DELETE /filmes/1).** Exemplo ilustrativo (timestamp e idioma das mensagens automáticas podem variar):

```json
{
  "status": 409,
  "erro": "Conflict",
  "mensagem": "Existem sessões vinculadas a este recurso.",
  "caminho": "/filmes/1",
  "timestamp": "2026-11-30T18:00:00",
  "campos": []
}
```

## 8. Como executar

### Execução completa — C5

Pré-requisitos: Git para clonar, Docker Desktop/Engine em execução com Compose v2, acesso à internet para baixar imagens e dependências na primeira build. Java, Maven e PostgreSQL locais não são necessários para executar a API em Docker.

```bash
git clone https://github.com/Nykona512/projeto-entretenimento-cultura.git
cd projeto-entretenimento-cultura
docker compose up
```

Se já tiver o repositório local, execute apenas `docker compose up` na raiz. A API é construída automaticamente quando necessário; PostgreSQL inicia com healthcheck, RabbitMQ inicializa em paralelo e o Flyway aplica V1, V2 e V3 no startup da API. Aguarde a mensagem de inicialização do Spring Boot e confira o Swagger. O RabbitMQ pode levar mais algum tempo para ficar pronto, sem bloquear a API.

| Serviço | Acesso no computador | Credenciais locais |
|---|---|---|
| Swagger UI | <http://localhost:8080/swagger-ui.html> | Sem autenticação |
| OpenAPI JSON | <http://localhost:8080/v3/api-docs> | Sem autenticação |
| PostgreSQL | `localhost:5437`, banco `projeto` | `projeto` / `projeto` |
| RabbitMQ AMQP | `localhost:5672`, vhost `/` | `cinema` / `cinema-local` |
| Painel RabbitMQ | <http://localhost:15672> | `cinema` / `cinema-local` |

O arquivo versionável `src/main/resources/application.properties` contém valores locais; o Compose injeta `SPRING_DATASOURCE_*` e `SPRING_RABBITMQ_*` para usar `postgres:5432` e `rabbitmq:5672` na rede interna. Não é necessário criar um `.env`. As portas publicadas são restritas à interface local (`127.0.0.1`). Não reutilize essas credenciais em produção.

Comandos úteis na raiz (em outro terminal se estiver usando `up` em primeiro plano):

```bash
docker compose config
docker compose ps
docker compose logs -f api
docker compose up --build -d
docker compose down
```

`down` preserva os volumes `postgres_data` e `rabbitmq_data`. **Não use `down -v` para reiniciar: ele remove os dados persistidos.** Encerre outra API local se a porta 8080 estiver ocupada. As portas 5437, 5672 e 15672 também precisam estar livres. Para rodar a API pelo Maven (opcional, requer JDK 21): pare o serviço `api`, inicie `postgres rabbitmq` com `docker compose up -d postgres rabbitmq` e execute `./mvnw spring-boot:run` (Windows: `.\mvnw.cmd spring-boot:run`).

### Testes automatizados

Com a stack ativa, execute:

```bash
python scripts/testar_etapa7.py --recriar
```

No Windows, `py` pode substituir `python`. Requer Python 3.10+ e não usa bibliotecas externas. A suíte chama as etapas 3–6, confere as 26 operações, Flyway e casos de limite. `--recriar` acrescenta o teste de persistência após `down/up` sem remover volumes. Os testes desligam temporariamente serviços e criam registros de teste; execute somente em desenvolvimento, sem outros usuários/testes concorrentes. Não utilize `python -O`. Consulte o [roteiro de validação](docs/testes-etapa7.md), inclusive para ambiente limpo.

Teste adicional de concorrência e recuperação da carta secreta (somente ambiente local):

```bash
python scripts/testar_carga_n3.py --requisicoes 100 --concorrencia 12 --relatorio carga-n3.json
```

Consulte [o roteiro de carga e robustez](docs/testes-carga-n3.md) para interpretar as métricas, testar a DLQ e registrar evidências. A revisão de desempenho acrescenta a V3 (índices) e desativa o log SQL por padrão; a configuração original 20/2000 foi validada pela equipe em testes IPv4 de até 3.000 tentativas. A configuração otimizada 100/500 também foi validada: 15.000 tentativas com 256 workers, 7.500 compras aprovadas, 7.500 rejeições esperadas e 5.000 eventos recuperados em 73,672 s, sem HTTP inesperados. Em oito testes IPv4, 43.800 tentativas e 14.600 eventos recuperados. Consulte [resultados consolidados](docs/resultados-benchmark-n3.md) e [benchmark e ajustes do Outbox](docs/benchmark-n3.md).

## 9. Cartas-desafio

### C5 — 📦 Arca (sorteada)

O `Dockerfile` usa Maven/JDK 21 para compilar `projeto-final-1.0-SNAPSHOT.jar` e JRE 21 para executar apenas o artefato final como usuário não root. O Compose inicia `api`, `postgres` e `rabbitmq`, com rede interna, volumes e healthchecks para os dois serviços de infraestrutura. O banco é a única dependência obrigatória de startup da API.

| Critério de aceite | Implementação / evidência |
|---|---|
| Imagem compila e executa a API Spring Boot | `Dockerfile` multi-stage, `docker compose up --build` |
| API e banco na mesma stack | `docker-compose.yml`, serviços `api` e `postgres` |
| Inicialização sem configuração manual adicional | `docker compose up` na raiz; Flyway e variáveis já configurados |

A containerização beneficia o sistema de cinema completo, incluindo suas regras de venda, persistência e mensageria, e não um serviço demonstrativo separado.

### C★ — 🚀 Mensageiro Interestelar (carta secreta)

RabbitMQ real executado no Compose e integração por Spring AMQP. A topologia é declarada por `RabbitMqConfig`: exchange direta `cinema.eventos`, routing key `sessao.estatisticas.atualizar`, fila durável `cinema.sessoes.estatisticas`. Mensagens rejeitadas sem requeue podem chegar à exchange `cinema.eventos.erros`, com chave `sessao.estatisticas.erro` e fila `cinema.sessoes.estatisticas.erros` (DLQ).

```mermaid
flowchart TD
    S["Service — escrita válida"] -->|Mesma transação| DB[("PostgreSQL — domínio e Outbox")]
    DB -->|Eventos pendentes| P["Producer agendado"]
    P --> MQ["RabbitMQ"]
    MQ --> CO["Consumer assíncrono"]
    CO --> E["Recibo e projeção no PostgreSQL"]
```

O diagrama resume o caminho lógico do evento. Os dois blocos que mencionam PostgreSQL correspondem ao mesmo banco. O commit da compra permite a resposta HTTP sem aguardar a publicação nem o consumo. A marcação da publicação e o processamento do consumer são concorrentes. Consulte o [fluxo detalhado de mensageria](docs/arquitetura.md#21-fluxo-assíncrono-e-fronteiras-da-compra) para ver as confirmações e as fronteiras transacionais.

| Critério de aceite | Implementação / evidência |
|---|---|
| Producer em broker real | `EventoProducer` publica via `RabbitTemplate`, confirma ACK e verifica retorno por ausência de rota |
| Consumer assíncrono separado | `EventoConsumer` (`@RabbitListener`) em thread própria; `ProcessamentoEvento` recalcula e grava as estatísticas |
| API responde quando o broker falha | `Outbox` registra evento na transação da compra; publicação agendada e novas tentativas sem bloquear a requisição |

A mensagem carrega `eventoId` e `sessaoId`. O producer agendado consulta o Outbox em lotes configuráveis (100 eventos por padrão), com intervalo configurável (500 ms por padrão) após a execução anterior; em caso de falha de publicação, adia o evento por 10 segundos e encerra o lote atual. A espera pela confirmação após o envio é limitada a 5 segundos. O consumidor valida a referência ao Outbox, ignora duplicatas via recibo e recalcula a projeção a partir do estado real do banco. A gravação da projeção e do recibo é atômica. O `InicializadorRabbitMq` tenta declarar a topologia e iniciar o listener em segundo plano. Falhas de consumo têm tentativas limitadas e rejeição final para a DLQ, quando aplicável.

Eventos são registrados na criação e alterações efetivas de sessões, compras, substituição e cancelamento de pedidos, emissão, mudança de tipo e exclusão de ingressos. Se um pedido mudar de sessão, ambas são afetadas. A exclusão de sessão sem ingressos remove a projeção via FK em cascata; eventos antigos não recriam sessões apagadas. A migration V2 também cria eventos para as sessões já cadastradas.

**Demonstração de falha:** em uma sessão futura com projeção atualizada, execute `docker compose stop rabbitmq`, registre uma compra válida (HTTP 201), consulte `GET /sessoes/{id}/estatisticas` (projeção anterior, `DESATUALIZADA`), execute `docker compose start rabbitmq` e consulte novamente até obter `ATUALIZADA` com a nova receita e ocupação. Não é necessário reiniciar a API. Use dados de teste. Ver [roteiros da carta secreta](docs/testes-etapa5.md) e [estatísticas](docs/testes-etapa6.md).

## 10. Documentação e validação

O grupo relatou aprovação dos testes executados da suíte integrada da Etapa 7 em seu ambiente local. O log completo, a opção `--recriar` e o teste em clone limpo não foram confirmados separadamente neste registro; a publicação da versão final no GitHub e a apresentação ainda devem ser conferidas pela equipe.

| Documento | Conteúdo |
|---|---|
| [Modelo de domínio](docs/modelo-de-dominio.md) | Entidades, cardinalidades, tabelas técnicas e migrations |
| [Arquitetura](docs/arquitetura.md) | Camadas, containers, topologia, transações e fluxo de falhas |
| [Contrato da API](docs/contrato-da-api.md) | DTOs, parâmetros, exemplos, restrições e estados |
| [Plano da Carta](docs/plano-da-carta.md) | Planejamento original da N3 |
| [Autoavaliação da N3](docs/autoavaliacao-n3.md) | Rubrica e evidências, sem atribuição de nota oficial |
| [Autoavaliação da Etapa 1](docs/autoavaliacao.md) | Registro histórico da N2 |
| [Testes da etapa 3](docs/testes-etapa3.md) | CRUD, filtros e regras |
| [Testes da etapa 4](docs/testes-etapa4.md) | Infraestrutura RabbitMQ |
| [Testes da etapa 5](docs/testes-etapa5.md) | Outbox, producer e consumer |
| [Testes da etapa 6](docs/testes-etapa6.md) | Estatísticas e consistência eventual |
| [Testes da etapa 7](docs/testes-etapa7.md) | Validação integrada e ambiente limpo |
| [Carga e robustez da carta secreta](docs/testes-carga-n3.md) | Concorrência, falhas, recuperação, idempotência e métricas |
| [Benchmark e ajustes do Outbox](docs/benchmark-n3.md) | Parâmetros, referência medida, metodologia e monitoramento |
| [Revisão final](docs/revisao-final-n3.md) | Auditoria de requisitos, alterações e limites da validação |
| [Resultados consolidados do benchmark](docs/resultados-benchmark-n3.md) | Oito execuções IPv4, comparação, diagnóstico e limitações |
| [Evidências dos benchmarks](docs/evidencias-n3/README.md) | Relatórios JSON públicos, sanitização e hashes SHA-256 |

### Slides sobre o projeto

[Slides técnicos — N3 (PDF)](docs/slides-n3.pdf)

Representação visual do domínio, arquitetura, cartas-desafio,
mensageria assíncrona e resultados dos testes de desempenho.
