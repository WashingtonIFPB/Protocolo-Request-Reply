package reqreply;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Lado servidor do protocolo: getRequest e sendReply sobre UDP, com filtragem
 * de duplicatas e histórico de respostas. Deve ser usado por uma única thread.
 */
public class ReqReplyServer implements AutoCloseable {

    /** Tempo em que uma resposta fica guardada no histórico. */
    private static final long HISTORY_TTL_MILLIS = 60_000;

    /** Última resposta enviada a um cliente. */
    private record HistoryEntry(int requestId, byte[] reply, long createdAt) {
    }

    private final DatagramSocket socket;
    private final Map<InetSocketAddress, HistoryEntry> history = new HashMap<>();
    private InetAddress clientHost;
    private int clientPort;
    private int repliesToDrop;

    /**
     * Cria o servidor.
     * Como faz: abre um socket UDP vinculado à porta informada.
     *
     * @param port porta de escuta (0 escolhe uma porta livre)
     * @throws SocketException se a porta estiver ocupada
     */
    public ReqReplyServer(int port) throws SocketException {
        this.socket = new DatagramSocket(port);
    }

    /**
     * Bloqueia até chegar uma requisição NOVA e a devolve ainda empacotada.
     * Como faz: recebe um datagrama, descarta o que for inválido, guarda o
     * endereço e a porta do cliente e consulta o histórico. Se for duplicata,
     * retransmite a resposta guardada sem entregar a requisição à aplicação; se
     * for mais antiga que a última atendida, descarta.
     *
     * @return os bytes da mensagem de requisição
     * @throws IOException em caso de erro no socket
     */
    public byte[] getRequest() throws IOException {
        byte[] buffer = new byte[Message.MAX_SIZE + 1];
        while (true) {
            DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
            socket.receive(packet);
            byte[] data = Arrays.copyOf(buffer, packet.getLength());
            Message request;
            try {
                request = Message.unmarshal(data, data.length);
            } catch (IOException e) {
                System.out.println("[servidor] datagrama inválido descartado");
                continue;
            }
            if (request.messageType() != Message.REQUEST) {
                continue;
            }
            clientHost = packet.getAddress();
            clientPort = packet.getPort();
            purgeHistory();

            HistoryEntry last = history.get(new InetSocketAddress(clientHost, clientPort));
            if (last != null) {
                // A subtração continua correta quando o inteiro dá a volta.
                int distance = request.requestId() - last.requestId();
                if (distance == 0) {
                    System.out.println("[servidor] requisição duplicada "
                            + request.requestId() + ": retransmitindo a resposta");
                    send(last.reply(), clientHost, clientPort);
                    continue;
                }
                if (distance < 0) {
                    System.out.println("[servidor] requisição antiga descartada");
                    continue;
                }
            }
            return data;
        }
    }

    /**
     * Envia a resposta ao cliente e a registra no histórico.
     * Como faz: lê o requestId da própria resposta, substitui a entrada anterior
     * desse cliente (uma nova requisição confirma a resposta anterior) e envia o
     * datagrama.
     *
     * @param reply      mensagem de resposta já empacotada
     * @param clientHost endereço do cliente
     * @param clientPort porta do cliente
     * @throws IOException se a resposta for inválida ou o envio falhar
     */
    public void sendReply(byte[] reply, InetAddress clientHost, int clientPort)
            throws IOException {
        int requestId = Message.unmarshal(reply, reply.length).requestId();
        history.put(new InetSocketAddress(clientHost, clientPort),
                new HistoryEntry(requestId, reply.clone(), System.currentTimeMillis()));
        if (repliesToDrop > 0) {
            repliesToDrop--;
            System.out.println("[servidor] SIMULAÇÃO: resposta " + requestId + " perdida");
            return;
        }
        send(reply, clientHost, clientPort);
    }

    /**
     * Informa o endereço do cliente da última requisição recebida.
     * Como faz: devolve o valor guardado por getRequest.
     *
     * @return endereço de Internet do cliente
     */
    public InetAddress getClientHost() {
        return clientHost;
    }

    /**
     * Informa a porta do cliente da última requisição recebida.
     * Como faz: devolve o valor guardado por getRequest.
     *
     * @return porta UDP do cliente
     */
    public int getClientPort() {
        return clientPort;
    }

    /**
     * Informa a porta em que o servidor escuta.
     * Como faz: consulta o socket.
     *
     * @return porta local
     */
    public int getPort() {
        return socket.getLocalPort();
    }

    /**
     * Recurso de TESTE: simula a perda das próximas respostas.
     * Como faz: guarda um contador que sendReply consome, registrando a resposta
     * no histórico mas sem enviá-la.
     *
     * @param count quantidade de respostas a perder
     */
    public void dropNextReplies(int count) {
        this.repliesToDrop = count;
    }

    /**
     * Envia bytes para um destino.
     * Como faz: monta um DatagramPacket e o envia pelo socket.
     */
    private void send(byte[] data, InetAddress host, int port) throws IOException {
        socket.send(new DatagramPacket(data, data.length, host, port));
    }

    /**
     * Limpa o histórico.
     * Como faz: remove as entradas mais velhas que HISTORY_TTL_MILLIS.
     */
    private void purgeHistory() {
        long limit = System.currentTimeMillis() - HISTORY_TTL_MILLIS;
        history.values().removeIf(entry -> entry.createdAt() < limit);
    }

    /** Fecha o socket. Como faz: chama close() no DatagramSocket. */
    @Override
    public void close() {
        socket.close();
    }
}
