package api.service;

/** Indica que uma operação viola uma regra de negócio (HTTP 400). */
public class RegraDeNegocioException extends RuntimeException {
    public RegraDeNegocioException(String mensagem) {
        super(mensagem);
    }
}
