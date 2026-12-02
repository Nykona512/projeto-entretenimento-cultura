package api.mensageria;

/** Contrato JSON da mensagem, sem entidades JPA ou dados pessoais. */
public record EventoSessao(long eventoId, long sessaoId) {
    public EventoSessao {
        if (eventoId <= 0 || sessaoId <= 0) {
            throw new IllegalArgumentException("Identificadores de evento e sessão devem ser positivos.");
        }
    }
}
