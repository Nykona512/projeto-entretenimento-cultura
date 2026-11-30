# N3 — Validação integrada (etapa 7)

Base: versão da etapa 6, incluindo a correção de importação de `MessageListenerContainer`. O grupo relatou funcionamento das etapas 2, 4, 5 e 6 e informou que os testes funcionais da etapa 3 passaram. Isso não significa que a nova suíte integrada já foi executada. Este documento não atribui nota nem registra resultados não observados.

## 1. Matriz de verificação

Referência: [enunciado N3, seções 2, 3, 5–8](https://github.com/placidodaniel/backend-aulas-satc/blob/main/Projeto%20Final/projeto-final.md).

| Item | Evidência disponível no projeto | Verificação final |
|---|---|---|
| Separação de responsabilidades | `api/controller`, `api/service`, `api/repository`, DTOs e mappers | Revisão do código |
| Modelo relacional | Filme, Sala, Sessao, Pedido e Ingresso; quatro coleções `@OneToMany` | V1 e validação Hibernate na inicialização |
| CRUD por entidade | Cinco Services com `create`, `getOne`, `getAll`, `update`, `delete`; cinco Controllers | Contrato OpenAPI e etapa 3 |
| Validação e retorno de erros | Anotações nos DTOs e `ApiExceptionHandler` | Etapas 3, 6 e 7 |
| Consultas paginadas | `Pageable`, `PaginaResponse`, `Paginacao` | Etapas 3 e 7: inclusive tamanho máximo e desempate |
| Filtros | Especificações JPA nos Services | Etapas 3 e 7: combinações e intervalos inválidos |
| Banco real | PostgreSQL, Flyway V1 e V2, volume persistente | Etapa 7 verifica histórico e persistência opcional |
| Contrato automático | springdoc e Swagger UI | OpenAPI: 26 operações esperadas |
| Configuração de desenvolvimento versionável | `application.properties`, variáveis no Compose | Conferir `git ls-files` após commit |
| Instruções de execução e exemplos | README e contrato da API | Revisão final da etapa 8 |
| Repositório público completo | Não verificado nesta etapa | Conferir visibilidade, branch e clone por outro integrante |
| Aplicação prática | Projeção de ocupação/receita por sessão e endpoint de consulta | Etapas 5–7 |
| C5: imagem da API | Dockerfile multi-stage | Build real em ambiente limpo |
| C5: aplicação e banco no Compose | `api`, `postgres`; adicionalmente `rabbitmq` | `docker compose config`, `ps`, acesso HTTP |
| C5: inicialização em um comando | `docker compose up` | Testar em ambiente limpo sem configuração manual |
| C★: envio real | `EventoProducer`, `Outbox`, confirmação e retorno AMQP | Etapa 5 verifica publicação e recibos |
| C★: processamento independente | `EventoConsumer`, `ProcessamentoEvento` | Etapas 5 e 6, projeção e reentrega |
| C★: tolerância a falha do broker | Escrita do evento na mesma transação, envio agendado | Etapas 5 e 6: compra sem broker e recuperação |

As regras R1 (cota de meia-entrada), R2 (intervalo de limpeza) e R3 (até seis ingressos) são mantidas. Os testes adicionais não substituem os anteriores. Não se pretende comprovar a carta C2 nem um deploy de produção.

## 2. Executar no ambiente local

Requisitos: Docker Desktop/Engine ativo, Docker Compose v2 e Python 3.10+ (sem dependências pip). Não rode em produção, com outro teste simultâneo ou enquanto alguém usa a API. Os scripts interrompem temporariamente RabbitMQ e API e criam registros próprios. Use banco de desenvolvimento. Execute na raiz do projeto:

```sh
docker compose up --build -d
python scripts/testar_etapa7.py --recriar
```

No Windows, `py` pode substituir `python`. Não use `python -O`. Se quiser evitar a recriação completa adicional, omita `--recriar`; as etapas 5 e 6 ainda interrompem o broker e a 5 reinicia a API. O script usa as portas e credenciais de desenvolvimento padrão, não um servidor remoto.

A execução verifica a configuração Compose, portas publicadas, infraestrutura real, histórico Flyway e contrato OpenAPI. Depois executa os scripts 3, 5 e 6, seguidos dos testes de limite. Com `--recriar`, executa `docker compose down` (sem `-v`) e `docker compose up -d` e verifica os mesmos pedidos, estatísticas e recibos depois da reinicialização.

Os novos casos cobrem: erros de Bean Validation; preço mínimo e precisão; campos de item ausentes; sala de um lugar com cota zero; lotação exata; arredondamento de meia-entrada de R$ 0,03 para R$ 0,02; empate de ordenação; limite de valor do pedido; sessão passada; ausência de evento em operações rejeitadas ou sem alteração.

O resultado esperado é `VALIDAÇÃO INTEGRADA N3 APROVADA (etapas 3–7).` com código de saída zero. Não basta ver parte dos `OK`: confirme o final. O teste aborta na primeira falha. Se houver falha, preserve o log, anote a etapa e execute `docker compose ps` e `docker compose logs --tail=150 api postgres rabbitmq`. Os scripts tentam limpar seus registros de negócio e restaurar serviços interrompidos; se houver falha de infraestrutura ou interrupção, pode ser preciso fazê-lo manualmente. Registros técnicos de eventos e recibos são mantidos intencionalmente. Não apague volumes para tentar corrigir falhas.

## 3. Teste em ambiente limpo (Windows PowerShell)

Recomendado antes da entrega, depois de os arquivos da etapa 7 estarem no repositório. Se possível, outro integrante deve clonar o repositório público em uma nova pasta. Em máquina diferente, sem containers conflitantes, basta seguir `docker compose up -d` e executar a suíte. Na mesma máquina, use o procedimento abaixo para não tocar nos volumes originais.

1. Na pasta do projeto habitual, encerre os containers com `docker compose down` **sem `-v`**. Encerre também a API pelo IntelliJ/Maven, se estiver ativa. O Compose tem nome padrão `projeto-final`, portas fixas e um nome fixo para o container PostgreSQL; dois ambientes não podem rodar simultaneamente sem alterar a configuração.
2. Em uma pasta separada com o código completo, abra um novo PowerShell. Confira que não existem containers conflitantes (`docker ps`). Use um nome de projeto temporário e exclusivo, que separa os volumes. Não use um nome de projeto já existente.

```powershell
$nomeTeste = 'n3validacao-' + [guid]::NewGuid().ToString('N').Substring(0,12)
$anterior = $env:COMPOSE_PROJECT_NAME
$env:COMPOSE_PROJECT_NAME = $nomeTeste
try {
    docker compose config --quiet
    if ($LASTEXITCODE -ne 0) { throw 'Compose inválido' }
    docker compose up -d
    if ($LASTEXITCODE -ne 0) { throw 'Falha ao iniciar a stack' }
    docker compose ps
    py scripts/testar_etapa7.py --recriar
    if ($LASTEXITCODE -ne 0) { throw 'Falha na validação' }
} finally {
    docker compose down
    if ($null -eq $anterior) { Remove-Item Env:COMPOSE_PROJECT_NAME -ErrorAction SilentlyContinue }
    else { $env:COMPOSE_PROJECT_NAME = $anterior }
    Write-Host "Projeto temporário: $nomeTeste (volumes mantidos)"
}
```

Use `python` no lugar de `py` se necessário. A primeira subida usa `up -d`, equivalente ao `up` exigido quanto à inicialização dos serviços (modo destacado). Os volumes temporários ficam preservados e podem ser inspecionados posteriormente; não são os volumes habituais. Volte à pasta e ao contexto Compose originais e execute `docker compose up -d` para retomar seu ambiente normal. Não execute `down -v` no ambiente habitual.

## 4. Evidências e limitações

Preencha após a execução real, sem marcar itens apenas porque aparecem no código:

- [ ] Build e inicialização sem passos manuais no ambiente limpo.
- [ ] Migrations V1 e V2 confirmadas, Swagger acessível.
- [ ] Suíte integrada completa e teste de recriação aprovados.
- [ ] Capturas/logs da publicação, consumo e recuperação do RabbitMQ.
- [ ] Repositório público clonado com sucesso e arquivos de configuração rastreados pelo Git.
- [ ] README completo e apresentação ensaiada (etapas 8–9).

Limitações conhecidas: sem autenticação nem pagamentos reais; fila/broker de nó único; consistência eventual sem prazo fixo; reprocessamento de DLQ manual; histórico técnico sem retenção automática; bloqueio transacional global serializa escritas do domínio. A suíte HTTP não é uma suíte unitária JUnit, não comprova alta disponibilidade ou teste de carga e não valida todos os casos possíveis. A compilação completa e execução real dependem do ambiente do grupo.
