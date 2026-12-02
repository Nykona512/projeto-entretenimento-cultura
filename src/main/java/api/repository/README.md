# Repositories

Os cinco repositories de domínio estendem `JpaRepository` e `JpaSpecificationExecutor`. `SessaoEstatisticasRepository` usa `JdbcTemplate` para ler a projeção e detectar eventos não processados em uma única consulta.
