package api.repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Consulta a projeção técnica sem expor entidades JPA nem recalcular vendas. */
@Repository
public class SessaoEstatisticasRepository {
    private final JdbcTemplate jdbc;

    public SessaoEstatisticasRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Dados(long sessaoId, Integer capacidade, Long vendidos, Long inteiras,
                        Long meias, BigDecimal receita, Instant atualizadoEm, boolean eventosPendentes) {}

    public Optional<Dados> buscar(long sessaoId) {
        // Uma única instrução: sessão, projeção e recibos são lidos no mesmo snapshot.
        // Um evento publicado, mas sem recibo, ainda está pendente de processamento.
        return jdbc.query("""
                SELECT s.id AS sessao_id, e.capacidade, e.ingressos_vendidos,
                       e.ingressos_inteira, e.ingressos_meia, e.receita_total, e.atualizado_em,
                       EXISTS (
                           SELECT 1 FROM evento_outbox o
                           WHERE o.sessao_id = s.id AND NOT EXISTS (
                               SELECT 1 FROM evento_processado p WHERE p.evento_id = o.id
                           )
                       ) AS eventos_pendentes
                FROM sessao s
                LEFT JOIN sessao_estatisticas e ON e.sessao_id = s.id
                WHERE s.id = ?
                """, (rs, n) -> {
            var atualizado = rs.getTimestamp("atualizado_em");
            return new Dados(rs.getLong("sessao_id"), rs.getObject("capacidade", Integer.class),
                    rs.getObject("ingressos_vendidos", Long.class), rs.getObject("ingressos_inteira", Long.class),
                    rs.getObject("ingressos_meia", Long.class), rs.getBigDecimal("receita_total"),
                    atualizado == null ? null : atualizado.toInstant(), rs.getBoolean("eventos_pendentes"));
        }, sessaoId).stream().findFirst();
    }
}
