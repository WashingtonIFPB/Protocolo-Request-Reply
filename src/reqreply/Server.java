package reqreply;

import java.io.IOException;

/** Programa servidor. */
public class Server {

    /**
     * Inicia o servidor e atende requisições em laço infinito.
     * Como faz: lê as opções da linha de comando e repete o ciclo getRequest,
     * executar a operação, sendReply.
     *
     * @param args [porta] [--perder N] [--atraso MILISSEGUNDOS]
     * @throws IOException          se a porta não puder ser usada
     * @throws InterruptedException se o atraso simulado for interrompido
     */
    public static void main(String[] args) throws IOException, InterruptedException {
        int port = 5000;
        int drop = 0;
        long delay = 0;
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--perder" -> drop = Integer.parseInt(args[++i]);
                case "--atraso" -> delay = Long.parseLong(args[++i]);
                default -> port = Integer.parseInt(args[i]);
            }
        }
        BankService service = new BankService();
        try (ReqReplyServer server = new ReqReplyServer(port)) {
            server.dropNextReplies(drop);
            System.out.println("[servidor] escutando na porta UDP " + server.getPort());
            while (true) {
                byte[] data = server.getRequest();
                Message request = Message.unmarshal(data, data.length);
                System.out.println("[servidor] requisição " + request.requestId()
                        + " operação " + request.operationId() + " de "
                        + server.getClientHost().getHostAddress() + ":" + server.getClientPort());
                Thread.sleep(delay);
                byte[] result = service.execute(request.operationId(), request.arguments());
                server.sendReply(Message.replyTo(request, result).marshal(),
                        server.getClientHost(), server.getClientPort());
            }
        }
    }
}
