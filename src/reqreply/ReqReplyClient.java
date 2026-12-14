package reqreply;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.Arrays;

/** Lado cliente do protocolo: implementa doOperation sobre UDP. */
public class ReqReplyClient implements AutoCloseable {

    private final DatagramSocket socket;
    private final int timeoutMillis;
    private final int maxAttempts;
    private int nextRequestId;

    /**
     * Cria um cliente com tempo limite de 1 segundo e 5 tentativas.
     * Como faz: delega para o construtor completo.
     *
     * @throws SocketException se o socket não puder ser aberto
     */
    public ReqReplyClient() throws SocketException {
        this(1000, 5);
    }

    /**
     * Cria um cliente configurável.
     * Como faz: abre um socket UDP em porta livre e inicia o contador de
     * requestId com o relógio, para que um novo processo que reutilize a mesma
     * porta não repita identificadores recentes.
     *
     * @param timeoutMillis espera máxima por resposta em cada tentativa (&gt; 0)
     * @param maxAttempts   número total de envios antes de desistir (&gt; 0)
     * @throws SocketException se o socket não puder ser aberto
     */
    public ReqReplyClient(int timeoutMillis, int maxAttempts) throws SocketException {
        if (timeoutMillis <= 0 || maxAttempts <= 0) {
            throw new IllegalArgumentException("timeout e tentativas devem ser positivos");
        }
        this.socket = new DatagramSocket();
        this.timeoutMillis = timeoutMillis;
        this.maxAttempts = maxAttempts;
        this.nextRequestId = (int) System.currentTimeMillis();
    }

    /**
     * Invoca uma operação remota e bloqueia até obter o resultado.
     * Como faz: gera um novo requestId, empacota a requisição e a envia. Espera
     * a resposta; se o tempo limite esgotar, retransmite a MESMA mensagem (mesmo
     * requestId), o que permite ao servidor reconhecer a duplicata.
     *
     * @param s           referência do servidor remoto
     * @param operationId operação a invocar
     * @param arguments   argumentos já empacotados
     * @return o resultado devolvido pelo servidor
     * @throws RequestTimeoutException se nenhuma resposta chegar
     * @throws IOException             em caso de erro no socket
     */
    public synchronized byte[] doOperation(RemoteRef s, int operationId, byte[] arguments)
            throws IOException {
        int requestId = nextRequestId++;
        byte[] data = new Message(Message.REQUEST, requestId, s, operationId, arguments)
                .marshal();
        DatagramPacket request = new DatagramPacket(data, data.length, s.address(), s.port());

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (attempt > 1) {
                System.out.println("[cliente] sem resposta, retransmitindo (tentativa "
                        + attempt + " de " + maxAttempts + ")");
            }
            socket.send(request);
            byte[] result = awaitReply(s, requestId);
            if (result != null) {
                return result;
            }
        }
        throw new RequestTimeoutException(
                "Nenhuma resposta após " + maxAttempts + " tentativas");
    }

    /**
     * Espera, dentro do tempo limite, a resposta da requisição atual.
     * Como faz: recebe datagramas até o prazo acabar e descarta os que vierem de
     * outro endereço, forem inválidos, não forem REPLY ou tiverem outro
     * requestId (resposta atrasada de uma chamada anterior).
     *
     * @param s         servidor de quem a resposta é esperada
     * @param requestId identificador da requisição atual
     * @return o resultado, ou null se o tempo esgotar
     * @throws IOException em caso de erro no socket
     */
    private byte[] awaitReply(RemoteRef s, int requestId) throws IOException {
        long deadline = System.nanoTime() + timeoutMillis * 1_000_000L;
        byte[] buffer = new byte[Message.MAX_SIZE + 1];
        while (true) {
            long remaining = (deadline - System.nanoTime()) / 1_000_000L;
            if (remaining <= 0) {
                return null;
            }
            socket.setSoTimeout((int) remaining);
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            try {
                socket.receive(packet);
            } catch (SocketTimeoutException e) {
                return null;
            }
            if (!packet.getAddress().equals(s.address()) || packet.getPort() != s.port()) {
                continue;
            }
            try {
                Message reply = Message.unmarshal(Arrays.copyOf(buffer, packet.getLength()),
                        packet.getLength());
                if (reply.messageType() == Message.REPLY && reply.requestId() == requestId) {
                    return reply.arguments();
                }
            } catch (IOException e) {
                System.out.println("[cliente] datagrama inválido descartado");
            }
        }
    }

    /** Fecha o socket. Como faz: chama close() no DatagramSocket. */
    @Override
    public void close() {
        socket.close();
    }
}
