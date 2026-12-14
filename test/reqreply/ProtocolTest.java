package reqreply;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

/** Testes automáticos do protocolo, sem bibliotecas externas. */
public class ProtocolTest {

    private static final InetAddress LOCAL = InetAddress.getLoopbackAddress();

    /**
     * Roda todos os testes. Como faz: chama um método por cenário; a primeira
     * falha lança AssertionError e encerra com erro.
     *
     * @param args não usado
     * @throws Exception se algum teste falhar
     */
    public static void main(String[] args) throws Exception {
        marshalling();
        normalCall();
        lostReplyExecutesOnce();
        noServer();
        staleReplyIgnored();
        System.out.println("TODOS OS TESTES PASSARAM");
    }

    /** Confere que empacotar e desempacotar preserva os campos. */
    private static void marshalling() throws IOException {
        Message m = new Message(Message.REQUEST, 7, new RemoteRef(LOCAL, 5000, "conta"),
                BankService.ECHO, bytes("olá"));
        byte[] data = m.marshal();
        Message copy = Message.unmarshal(data, data.length);
        check(copy.requestId() == 7 && copy.remoteRef().equals(m.remoteRef())
                && text(copy.arguments()).equals("olá"), "empacotamento");
    }

    /** Chamada sem falhas, com servidor em outra thread. */
    private static void normalCall() throws Exception {
        try (ReqReplyServer server = start(0);
             ReqReplyClient client = new ReqReplyClient(500, 3)) {
            byte[] r = client.doOperation(ref(server.getPort()), BankService.SUM, bytes("2 3 5"));
            check(text(r).equals("10"), "chamada normal");
        }
    }

    /** A resposta se perde, o cliente retransmite e o depósito ocorre uma vez. */
    private static void lostReplyExecutesOnce() throws Exception {
        try (ReqReplyServer server = start(1);
             ReqReplyClient client = new ReqReplyClient(300, 3)) {
            RemoteRef ref = ref(server.getPort());
            byte[] r = client.doOperation(ref, BankService.DEPOSIT, bytes("100"));
            check(text(r).equals("100"), "resposta retransmitida");
            r = client.doOperation(ref, BankService.BALANCE, bytes(""));
            check(text(r).equals("100"), "execução no máximo uma vez");
        }
    }

    /** Sem servidor respondendo, doOperation lança exceção. */
    private static void noServer() throws Exception {
        try (DatagramSocket mute = new DatagramSocket(0);
             ReqReplyClient client = new ReqReplyClient(100, 2)) {
            boolean timedOut = false;
            try {
                client.doOperation(ref(mute.getLocalPort()), BankService.ECHO, bytes("x"));
            } catch (RequestTimeoutException expected) {
                timedOut = true;
            }
            check(timedOut, "tempo limite");
        }
    }

    /** Uma resposta com requestId errado é descartada. */
    private static void staleReplyIgnored() throws Exception {
        try (DatagramSocket fake = new DatagramSocket(0);
             ReqReplyClient client = new ReqReplyClient(1000, 2)) {
            Thread thread = new Thread(() -> {
                try {
                    DatagramPacket p = new DatagramPacket(new byte[Message.MAX_SIZE], Message.MAX_SIZE);
                    fake.receive(p);
                    Message q = Message.unmarshal(p.getData(), p.getLength());
                    Message old = new Message(Message.REPLY, q.requestId() - 1, q.remoteRef(),
                            q.operationId(), bytes("antiga"));
                    for (Message m : new Message[] {old, Message.replyTo(q, bytes("certa"))}) {
                        byte[] d = m.marshal();
                        fake.send(new DatagramPacket(d, d.length, p.getSocketAddress()));
                    }
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
            });
            thread.start();
            byte[] r = client.doOperation(ref(fake.getLocalPort()), BankService.ECHO, bytes("x"));
            check(text(r).equals("certa"), "resposta atrasada ignorada");
            thread.join();
        }
    }

    /**
     * Sobe um servidor em porta livre, atendendo em uma thread de fundo.
     * O parâmetro drop indica quantas respostas serão perdidas de propósito.
     */
    private static ReqReplyServer start(int drop) throws IOException {
        ReqReplyServer server = new ReqReplyServer(0);
        server.dropNextReplies(drop);
        BankService service = new BankService();
        Thread thread = new Thread(() -> {
            try {
                while (true) {
                    byte[] d = server.getRequest();
                    Message q = Message.unmarshal(d, d.length);
                    byte[] result = service.execute(q.operationId(), q.arguments());
                    server.sendReply(Message.replyTo(q, result).marshal(),
                            server.getClientHost(), server.getClientPort());
                }
            } catch (IOException e) {
                // O socket foi fechado ao fim do teste.
            }
        });
        thread.setDaemon(true);
        thread.start();
        return server;
    }

    /** Cria a referência para um servidor local. */
    private static RemoteRef ref(int port) {
        return new RemoteRef(LOCAL, port, "conta");
    }

    /** Converte texto em bytes UTF-8. */
    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    /** Converte bytes UTF-8 em texto. */
    private static String text(byte[] b) {
        return new String(b, StandardCharsets.UTF_8);
    }

    /** Verifica uma condição e imprime o resultado. */
    private static void check(boolean condition, String name) {
        if (!condition) {
            throw new AssertionError("FALHOU: " + name);
        }
        System.out.println("OK: " + name);
    }
}
