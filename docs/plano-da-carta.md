# Plano da Carta — Projeto Final (N3)

**Projeto:** Sistema de Ingressos de Cinema  
**Disciplina:** Backend — Engenharia de Software (SATC, 2026.2)  
**Professor:** Daniel Plácido

## 1. Integrantes

- Lucas Raupp Ferreira
- João Victor
- Victor Valentim Brignoli

## 2. Cartas e objetivo

**Carta sorteada:** C5 — 📦 Arca (Aula 16: Infraestrutura).

O objetivo é containerizar a API Spring Boot, mantendo a persistência em PostgreSQL e as regras de negócio da Etapa 1. Será criado um `Dockerfile` multi-stage para compilar e executar a aplicação com Java 21. O `docker-compose.yml` será ampliado para iniciar a API e o banco de dados com o comando `docker compose up`, sem compilação manual, preservando os dados em volume e executando as migrations do Flyway automaticamente.

**Carta adicional:** C★ — 🚀 Mensageiro Interestelar (carta secreta).

Será utilizado RabbitMQ como broker real, também executado pelo Docker Compose. Após uma compra válida, um producer publicará um evento de compra registrada. Um consumer independente da requisição HTTP processará o evento de forma assíncrona, atualizando estatísticas de venda e ocupação das sessões. O registro da compra continuará disponível mesmo quando o broker estiver indisponível.

**Aplicação prática escolhida:** Processamento em Tempo Real, por meio do consumo assíncrono dos eventos de compra. As estatísticas utilizarão os dados das entidades existentes, sem introduzir novas entidades de negócio apenas para atender à aplicação prática.

## 3. Entidades e rotas afetadas

| Entidade | Rotas | Impacto previsto |
|---|---|---|
| `Filme` | `/filmes` | Execução em container; adequação do CRUD e da listagem. |
| `Sala` | `/salas` | Execução em container; adequação do CRUD e da listagem, preservando a capacidade das salas. |
| `Sessao` | `/sessoes` | Adequação do CRUD e da listagem; origem dos dados de ocupação e referência das estatísticas. |
| `Pedido` | `POST /pedidos`, `/pedidos/{id}` e listagem prevista | Registro transacional da compra e do evento pendente; consulta e adequação do CRUD. |
| `Ingresso` | `/ingressos` | Emissão associada ao pedido; origem dos dados de vendas; adequação das operações do Service e da listagem. |

Será disponibilizada a rota proposta `GET /sessoes/{id}/estatisticas`, com quantidade de ingressos vendidos, quantidade de inteiras e meias, receita e ocupação da sessão. As estatísticas serão eventualmente consistentes; a disponibilidade de ingressos continuará sendo validada diretamente no banco de dados.

As regras R1 (cota de 40% de meias e preço de 50% da inteira), R2 (ausência de sobreposição de sessões, incluindo 20 minutos de limpeza) e R3 (até seis ingressos por pedido) serão preservadas. Alterações e exclusões não poderão contornar essas regras; quando afetarem as estatísticas, também deverão provocar sua atualização assíncrona.

## 4. Dependências e infraestrutura

Para a C5, não será necessária uma nova dependência Maven: serão utilizados o Maven 3.9.12 (mesma versão do Maven Wrapper) na imagem de build, o plugin Spring Boot existente e imagens Docker compatíveis com Java 21 e PostgreSQL 16. O Maven Wrapper permanece disponível para execução local.

Para a carta secreta, será adicionada ao `pom.xml` a dependência abaixo, com versão gerenciada pelo Spring Boot:

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-amqp</artifactId>
</dependency>
```

Também serão utilizados o agendamento do Spring para publicação periódica e o PostgreSQL/Flyway já existentes. O padrão Transactional Outbox será implementado com uma tabela técnica de eventos pendentes, não como uma nova entidade do domínio. O Docker Compose terá os serviços `api`, `postgres` e `rabbitmq`; as configurações de conexão terão valores locais de desenvolvimento e poderão ser sobrescritas por variáveis de ambiente.

## 5. Principais riscos técnicos

- **Indisponibilidade do RabbitMQ:** salvar a compra e o evento pendente na mesma transação do PostgreSQL. Um publisher agendado, separado da requisição, tentará enviar os eventos com timeout limitado e confirmação de publicação pelo broker. Eventos sem confirmação permanecerão pendentes para nova tentativa.
- **Mensagens duplicadas ou fora de ordem:** o consumer deverá ser idempotente e atualizar as estatísticas a partir dos dados persistidos, sem somar valores novamente a cada reentrega. A fila será durável e a mensagem será confirmada após o processamento bem-sucedido.
- **Inicialização dos containers:** configurar o endereço interno do PostgreSQL, o healthcheck do banco e a dependência de inicialização da API em relação ao banco. O RabbitMQ não deverá ser uma condição obrigatória para a API continuar operando.
- **Integridade do domínio:** manter a validação síncrona de capacidade, cota, horários e limite de ingressos, inclusive ao ampliar o CRUD. Não utilizar estatísticas assíncronas para autorizar compras.

## 6. Critérios de verificação

- [ ] Executar `docker compose up` em uma cópia limpa do repositório e acessar o Swagger da API.
- [ ] Cadastrar filme, sala e sessão; registrar e consultar um pedido persistido no PostgreSQL.
- [ ] Comprovar a publicação no RabbitMQ e o consumo assíncrono, verificando as estatísticas da sessão.
- [ ] Interromper o RabbitMQ, efetuar uma compra válida e verificar a resposta HTTP 201 sem aguardar o broker.
- [ ] Reiniciar o RabbitMQ e verificar o envio dos eventos pendentes e a atualização correta das estatísticas, inclusive em caso de reentrega.
- [ ] Verificar o CRUD, os relacionamentos JPA, a paginação, a ordenação, os filtros e as regras R1, R2 e R3.
- [ ] Atualizar o README, o contrato da API e o modelo de domínio conforme a implementação final.

**Referência:** [Enunciado do Projeto Final (N3)](https://github.com/placidodaniel/backend-aulas-satc/blob/main/Projeto%20Final/projeto-final.md).
