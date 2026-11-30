package api.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Serializa as escritas do domínio no PostgreSQL, inclusive entre instâncias da API.
 * Deve ser chamado antes de ler entidades em cada operação de escrita.
 * O lock é liberado pelo PostgreSQL no commit ou rollback da transação.
 */
@Component
public class EscritaCinema {
    private final JdbcTemplate jdbc;

    public EscritaCinema(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bloquear() {
        jdbc.queryForObject("select 1 from pg_advisory_xact_lock(731026, 1)", Integer.class);
    }
}
