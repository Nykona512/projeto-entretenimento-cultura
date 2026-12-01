# Revisão final da N3

Esta revisão contempla o código-fonte do projeto na versão final da N3 e registra o histórico das verificações realizadas. O enunciado oficial está em [Projeto Final](https://github.com/placidodaniel/backend-aulas-satc/blob/main/Projeto%20Final/projeto-final.md).

## Requisitos e evidências

| Requisito | Evidência no código |
|---|---|
| Camadas, CRUD e entidades | Cinco Controllers, cinco Services de domínio, cinco repositories JPA, quatro relações `@OneToMany` |
| DTOs, validação e erros | `api/dto`, `ApiExceptionHandler`, `@Valid` e Bean Validation |
| Consultas | `Pageable`, `JpaSpecificationExecutor`, `Paginacao`, filtros opcionais |
| PostgreSQL e OpenAPI | `application.properties`, Flyway, `OpenApiConfig`, Compose |
| C5 | Dockerfile multi-stage, Compose com API, banco e broker; inicialização com um comando |
| C★ — producer | `EventoProducer`, mensagens persistentes, publisher confirms, returns |
| C★ — consumer | `EventoConsumer` em thread independente dentro do mesmo processo Java; `ProcessamentoEvento` transacional |
| C★ — desacoplamento | `Outbox.registrar` na transação do domínio; nenhum acesso ao broker na rota de compra |
| Aplicação prática | `GET /sessoes/{id}/estatisticas`, projeção de ocupação e receita, estados explícitos |
| Documentação | README em nove seções exigidas e documentação complementar em `docs` |

A interpretação de consumer separado como processo/container independente não é explicitada no enunciado; o projeto usa uma classe/listener e thread separadas do producer, na mesma JVM. A equipe deve demonstrar esse desacoplamento e confirmar com o professor se houver exigência adicional de deploy. O teste não mede uma meta oficial de requisições/s, pois o enunciado não a define. A publicação em repositório público e o clone limpo são verificações da equipe.

## Alterações

- Formatação de Java: imports explícitos e ordenados, chaves em condicionais, DTOs e encadeamentos mais legíveis, comentários e READMEs internos coerentes com cinema.
- Swagger: título e versão da N3; exemplos de erro do domínio; mensagem de data/hora corrigida. As 26 operações e suas regras permanecem iguais.
- V3: quatro índices para consultas de Outbox, ingressos e sessões. V1 e V2 preservadas byte a byte. SQL do Hibernate desligado por padrão; opção de depuração `SPRING_JPA_SHOW_SQL=true`.
- Teste de carga e falhas, documentação de execução, verificação V3 na suíte integrada. Corrigida interpretação de argumentos do script de etapa 3 quando importado por outros testes.
- `.editorconfig` para padronizar edições futuras. POM e Compose receberam somente ajustes de comentários. Caches Python gerados não fazem parte dos arquivos versionados.

## Verificação desta revisão

A análise sintática com o parser do JDK 21 passou para 58 arquivos Java. A comparação estrutural das árvores sintáticas (desconsiderando imports, comentários e blocos de uma instrução em condicionais) só detectou mudanças nos metadados de OpenAPI e textos/exemplos de erro. Os seis scripts Python passaram na análise sintática. Simulações das funções de carga verificaram percentis, distribuição HTTP, rejeição de HTTP 500, conferência de IDs e limpeza paginada de 401 registros. POM e YAML foram lidos e comparados semanticamente com o original; V1 e V2 intactas; nomes e colunas dos quatro índices conferidos. As simulações não medem o sistema real.

A revisão estática original não incluiu compilação Maven com dependências nem execução integrada de PostgreSQL, RabbitMQ e Docker. Posteriormente, a equipe executou os benchmarks reais registrados na seção seguinte. A regressão integrada da versão final com `--recriar` e a execução em clone limpo ainda não estão confirmadas separadamente neste registro; recomenda-se conferi-las antes da entrega. O [roteiro de carga](testes-carga-n3.md) permanece disponível para reprodução dos testes. Não há garantia de capacidade máxima, entrega exatamente uma vez, recuperação automática de DLQ ou alta disponibilidade. O lock global é um compromisso de consistência; não foi substituído sem testes reais.

## Revisão posterior: benchmark

A equipe aprovou os testes de carga IPv4 com 12, 32 e 64 workers na configuração original 20/2000. A revisão posterior tornou os parâmetros do Outbox configuráveis, manteve o lock e a lógica de entrega e ampliou os testes. Ver [benchmark e ajustes do Outbox](benchmark-n3.md) para a metodologia. A equipe aprovou cinco testes com a configuração nova, incluindo 15.000 tentativas com 256 workers; consulte os [resultados consolidados](resultados-benchmark-n3.md). A análise original acima é um registro histórico e não substitui os relatórios reais posteriores. As verificações descritas acima referem-se à revisão anterior.
