package reqreply;

import java.io.IOException;

/** Lançada quando nenhuma resposta chega após todas as tentativas. */
public class RequestTimeoutException extends IOException {

    private static final long serialVersionUID = 1L;

    /**
     * Cria a exceção.
     * Como faz: repassa a mensagem explicativa para IOException.
     *
     * @param message descrição da falha
     */
    public RequestTimeoutException(String message) {
        super(message);
    }
}
