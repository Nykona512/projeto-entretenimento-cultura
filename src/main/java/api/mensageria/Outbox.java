package api.mensageria;

import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Persistência técnica do Outbox; compartilha a transação JPA do domínio. */
@Repository
public class Outbox {
    private final JdbcTemplate jdbc;

    public Outbox(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(long sessaoId) {
        jdbc.update("INSERT INTO evento_outbox (sessao_id) VALUES (?)", sessaoId);
    }

    // A consulta e os updates abaixo são operações curtas; nenhuma transação
    // permanece aberta enquanto o publisher espera uma confirmação do broker.
    public List<EventoSessao> pendentes(int tamanhoLote) {
        return jdbc.query("""
                SELECT id, sessao_id FROM evento_outbox
                WHERE publicado_em IS NULL AND tentar_apos <= now()
                ORDER BY tentar_apos, id LIMIT ?
                """, (rs, n) -> new EventoSessao(rs.getLong("id"), rs.getLong("sessao_id")), tamanhoLote);
    }

    public void confirmar(long id) {
        jdbc.update("""
                UPDATE evento_outbox SET publicado_em = now(), tentativas = tentativas + 1, ultimo_erro = NULL
                WHERE id = ? AND publicado_em IS NULL
                """, id);
    }

    public void adiar(long id, String erro) {
        String texto = erro == null ? "Falha de publicação" : erro;
        jdbc.update("""
                UPDATE evento_outbox SET tentativas = tentativas + 1,
                    tentar_apos = now() + interval '10 seconds', ultimo_erro = ?
                WHERE id = ? AND publicado_em IS NULL
                """, texto.substring(0, Math.min(500, texto.length())), id);
    }
}
