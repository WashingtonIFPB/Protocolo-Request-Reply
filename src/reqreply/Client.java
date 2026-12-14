package reqreply;

import java.io.IOException;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Programa cliente de linha de comando. */
public class Client {

    /**
     * Executa uma operação remota e imprime o resultado.
     * Como faz: traduz o nome da operação para operationId, monta a referência
     * remota e chama doOperation.
     *
     * @param args host porta operação [argumentos...]
     * @throws IOException em caso de erro de rede
     */
    public static void main(String[] args) throws IOException {
        if (args.length < 3) {
            System.out.println("Uso: Client <host> <porta> <eco|soma|depositar|saldo> [args]");
            return;
        }
        int operation = switch (args[2]) {
            case "eco" -> BankService.ECHO;
            case "soma" -> BankService.SUM;
            case "depositar" -> BankService.DEPOSIT;
            case "saldo" -> BankService.BALANCE;
            default -> Integer.parseInt(args[2]);
        };
        String text = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
        RemoteRef ref = new RemoteRef(InetAddress.getByName(args[0]),
                Integer.parseInt(args[1]), "conta");
        try (ReqReplyClient client = new ReqReplyClient()) {
            byte[] result = client.doOperation(ref, operation,
                    text.getBytes(StandardCharsets.UTF_8));
            System.out.println("Resposta: " + new String(result, StandardCharsets.UTF_8));
        } catch (RequestTimeoutException e) {
            System.out.println("Falha: " + e.getMessage());
            System.exit(1);
        }
    }
}
