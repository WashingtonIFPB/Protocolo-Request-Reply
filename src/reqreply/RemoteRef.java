package reqreply;

import java.net.InetAddress;

/**
 * Referência para um servidor remoto (campo remoteReference da Figura 5.4).
 *
 * @param address  endereço de Internet do servidor
 * @param port     porta UDP em que o servidor escuta
 * @param objectId nome do objeto/serviço remoto dentro do servidor
 */
public record RemoteRef(InetAddress address, int port, String objectId) {
}
