package api.mensageria;

import api.service.EscritaCinema;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Atualiza a projeção e registra o recibo na mesma transação do PostgreSQL. */
@Service
public class ProcessamentoEvento {
    private final JdbcTemplate jdbc;
    private final EscritaCinema escrita;

    public ProcessamentoEvento(JdbcTemplate jdbc, EscritaCinema escrita) {
        this.jdbc = jdbc;
        this.escrita = escrita;
    }

    @Transactional
    public boolean processar(EventoSessao evento) {
        // Mesmo lock das escritas do domínio: não deixa uma projeção antiga
        // sobrescrever outra mais nova e evita corrida com exclusão de sessão.
        escrita.bloquear();
        Boolean valido = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM evento_outbox WHERE id = ? AND sessao_id = ?)
                """, Boolean.class, evento.eventoId(), evento.sessaoId());
        if (!Boolean.TRUE.equals(valido)) {
            throw new AmqpRejectAndDontRequeueException("Evento não corresponde ao Outbox.");
        }
        int inseridos = jdbc.update("""
                INSERT INTO evento_processado (evento_id) VALUES (?) ON CONFLICT DO NOTHING
                """, evento.eventoId());
        if (inseridos == 0) {
            return false;
        }

        // Recalcula o estado atual; não soma deltas que poderiam chegar fora de ordem.
        // Se a sessão foi excluída, SELECT não retorna linhas (a FK já removeu a projeção).
        jdbc.update("""
                INSERT INTO sessao_estatisticas (sessao_id, capacidade, ingressos_vendidos,
                    ingressos_inteira, ingressos_meia, receita_total, atualizado_em)
                SELECT s.id, sa.capacidade, count(i.id),
                    count(i.id) FILTER (WHERE i.tipo = 'INTEIRA'),
                    count(i.id) FILTER (WHERE i.tipo = 'MEIA'), coalesce(sum(i.valor), 0), now()
                FROM sessao s JOIN sala sa ON sa.id = s.sala_id
                LEFT JOIN ingresso i ON i.sessao_id = s.id
                WHERE s.id = ? GROUP BY s.id, sa.capacidade
                ON CONFLICT (sessao_id) DO UPDATE SET capacidade = excluded.capacidade,
                    ingressos_vendidos = excluded.ingressos_vendidos,
                    ingressos_inteira = excluded.ingressos_inteira,
                    ingressos_meia = excluded.ingressos_meia,
                    receita_total = excluded.receita_total, atualizado_em = excluded.atualizado_em
                """, evento.sessaoId());
        return true;
    }
}
