# Validação da etapa 3 — requisitos gerais da N3

## Como executar

1. Abra o Docker Desktop e, na raiz do projeto, execute `docker compose config`.
2. Execute `docker compose up --build` (não use `down -v`). Aguarde `Started Application`.
3. Acesse `http://localhost:8080/swagger-ui.html` e confira as cinco rotas de cada entidade.
4. Em outro terminal, execute `python scripts/testar_etapa3.py` (ou `py scripts/testar_etapa3.py` no Windows; requer Python 3.10+). O script não precisa de bibliotecas externas.

O teste usa a API HTTP real e registros com prefixo aleatório, em sessões futuras. Ele verifica, entre outros casos: paginação, ordenação, filtros, atualização, exclusão, 400/404/409, R1/R2/R3, total do pedido, rollback de uma alteração e duas compras concorrentes disputando a capacidade. Tenta remover apenas os próprios dados ao terminar; se a API falhar ou a limpeza for interrompida, podem sobrar registros com o prefixo mostrado. Use um banco local de desenvolvimento, de preferência sem dados importantes.

## Verificação manual adicional

- Abra cada coleção com `page=0&size=2&sort=id,desc` e confira `content` e `totalElements`.
- Teste `GET /sessoes?inicioDe=2027-01-01T00:00:00&inicioAte=2028-01-01T00:00:00` e um intervalo invertido (400).
- Teste `GET /pedidos?dataDe=2020-01-01T00:00:00` e um campo inválido de ordenação (400).
- Com IDs reais, teste o GET individual, atualização e exclusão das entidades sem vínculos. Confirme 404 após excluir.
- Teste compra para sessão passada (400) e cadastro de filme sem título (400).
- Reinicie os containers sem `-v` e confirme que os dados existentes continuam no banco.

## Limites da validação

O script é uma ferramenta de regressão HTTP, não substitui a compilação Maven, o startup do Spring/Hibernate ou uma suíte JUnit. A suíte integrada reúne os casos funcionais com as verificações de mensageria e persistência; consulte [testes integrados](testes-etapa7.md).
