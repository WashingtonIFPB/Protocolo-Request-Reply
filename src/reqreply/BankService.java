package reqreply;

import java.nio.charset.StandardCharsets;

/** Aplicação de exemplo que usa o protocolo: um pequeno serviço de conta. */
public class BankService {

    public static final int ECHO = 1;
    public static final int SUM = 2;
    public static final int DEPOSIT = 3;
    public static final int BALANCE = 4;

    private long balance;

    /**
     * Executa a operação pedida (despachante).
     * Como faz: converte os bytes em texto UTF-8, escolhe a operação pelo
     * operationId e devolve o resultado como texto. Erros de entrada viram uma
     * resposta iniciada por "ERRO:".
     *
     * @param operationId número da operação
     * @param arguments   texto em UTF-8, com números separados por espaço
     * @return resultado em UTF-8
     */
    public byte[] execute(int operationId, byte[] arguments) {
        String input = new String(arguments, StandardCharsets.UTF_8).trim();
        String output;
        try {
            output = switch (operationId) {
                case ECHO -> input;
                case SUM -> String.valueOf(sum(input));
                case DEPOSIT -> String.valueOf(deposit(Long.parseLong(input)));
                case BALANCE -> String.valueOf(balance);
                default -> "ERRO: operação desconhecida " + operationId;
            };
        } catch (IllegalArgumentException | ArithmeticException e) {
            output = "ERRO: argumento inválido";
        }
        return output.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Soma inteiros. Como faz: separa o texto por espaços e acumula os valores,
     * acusando erro em caso de estouro.
     */
    private long sum(String input) {
        long total = 0;
        for (String part : input.split("\\s+")) {
            total = Math.addExact(total, Long.parseLong(part));
        }
        return total;
    }

    /**
     * Deposita um valor (operação NÃO idempotente).
     * Como faz: recusa valores não positivos e soma o valor ao saldo.
     */
    private long deposit(long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("valor deve ser positivo");
        }
        balance = Math.addExact(balance, amount);
        return balance;
    }
}
