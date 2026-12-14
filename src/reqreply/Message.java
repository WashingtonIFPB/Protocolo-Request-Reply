package reqreply;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;

/**
 * Mensagem de requisição ou de resposta, com os campos da Figura 5.4.
 *
 * @param messageType {@link #REQUEST} (0) ou {@link #REPLY} (1)
 * @param requestId   identificador gerado pelo cliente e copiado na resposta
 * @param remoteRef   referência do objeto remoto invocado
 * @param operationId número da operação a executar
 * @param arguments   argumentos (na requisição) ou resultado (na resposta)
 */
public record Message(int messageType, int requestId, RemoteRef remoteRef,
                      int operationId, byte[] arguments) {

    public static final int REQUEST = 0;
    public static final int REPLY = 1;

    /** Tamanho máximo de uma mensagem em um datagrama (8 KB). */
    public static final int MAX_SIZE = 8192;

    /**
     * Cria a resposta correspondente a uma requisição.
     * Como faz: copia requestId, remoteRef e operationId da requisição, muda o
     * tipo para REPLY e coloca o resultado no lugar dos argumentos.
     *
     * @param request requisição que está sendo respondida
     * @param result  bytes do resultado
     * @return a mensagem de resposta
     */
    public static Message replyTo(Message request, byte[] result) {
        return new Message(REPLY, request.requestId, request.remoteRef,
                request.operationId, result);
    }

    /**
     * Empacota (marshalling) a mensagem em um vetor de bytes.
     * Como faz: grava os campos em ordem fixa com DataOutputStream (inteiros em
     * big-endian). Vetores de tamanho variável são precedidos pelo tamanho.
     *
     * @return os bytes que serão enviados no datagrama
     * @throws IllegalArgumentException se passar de {@link #MAX_SIZE} bytes
     */
    public byte[] marshal() {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeInt(messageType);
            out.writeInt(requestId);
            byte[] ip = remoteRef.address().getAddress();
            out.writeByte(ip.length);
            out.write(ip);
            out.writeInt(remoteRef.port());
            out.writeUTF(remoteRef.objectId());
            out.writeInt(operationId);
            out.writeInt(arguments.length);
            out.write(arguments);
            if (bytes.size() > MAX_SIZE) {
                throw new IllegalArgumentException(
                        "Mensagem maior que " + MAX_SIZE + " bytes");
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Desempacota (unmarshalling) um vetor de bytes em uma mensagem.
     * Como faz: lê os campos na mesma ordem de {@link #marshal()} e valida o
     * tipo e os tamanhos antes de criar o objeto.
     *
     * @param data   buffer recebido
     * @param length quantidade de bytes válidos no buffer
     * @return a mensagem reconstruída
     * @throws IOException se os bytes não formarem uma mensagem válida
     */
    public static Message unmarshal(byte[] data, int length) throws IOException {
        if (length > MAX_SIZE) {
            throw new IOException("Mensagem grande demais");
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(data, 0, length));
        int type = in.readInt();
        if (type != REQUEST && type != REPLY) {
            throw new IOException("messageType inválido: " + type);
        }
        int requestId = in.readInt();
        byte[] ip = new byte[in.readUnsignedByte()];
        in.readFully(ip);
        InetAddress address = InetAddress.getByAddress(ip);
        int port = in.readInt();
        String objectId = in.readUTF();
        int operationId = in.readInt();
        int size = in.readInt();
        if (size < 0 || size != in.available()) {
            throw new IOException("Tamanho dos argumentos inconsistente");
        }
        byte[] arguments = new byte[size];
        in.readFully(arguments);
        return new Message(type, requestId,
                new RemoteRef(address, port, objectId), operationId, arguments);
    }
}
