package api.service;

/** Operação incompatível com o estado atual de um recurso. */
public class ConflitoException extends RuntimeException {
    public ConflitoException(String mensagem) {
        super(mensagem);
    }
}
