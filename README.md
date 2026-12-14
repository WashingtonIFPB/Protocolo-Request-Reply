# Protocolo Request-Reply sobre UDP (Java)

Aluno: Washington Ferreira de Melo Júnior

Implementação do protocolo de requisição-resposta descrito na seção 5.2 de
*Sistemas Distribuídos: Conceitos e Projeto* (Coulouris et al.), usando
`DatagramSocket`, sem bibliotecas externas.

## O que foi implementado

| Conceito do livro | Onde está |
|---|---|
| Primitivas `doOperation`, `getRequest`, `sendReply` (Fig. 5.3) | `ReqReplyClient`, `ReqReplyServer` |
| Estrutura da mensagem (Fig. 5.4) | `Message`, `RemoteRef` |
| Identificador: `requestId` + IP e porta do remetente | `doOperation`, `getRequest` |
| Tempo limite e retransmissão | `doOperation`, `awaitReply` |
| Filtragem de requisições duplicadas | `getRequest` |
| Histórico para retransmitir respostas | `sendReply`, `purgeHistory` |

É um protocolo **RR** (requisição-resposta) com semântica **no máximo uma vez**:
o cliente retransmite, e o servidor não reexecuta uma requisição já atendida.
A garantia vale enquanto o servidor não reiniciar e dentro do tempo de vida do
histórico (60 s).

```
Cliente                                Servidor
doOperation ---- requisição (id=N) ---> getRequest
   (espera)                             executa a operação
            <--- resposta (id=N) ------ sendReply (guarda no histórico)
```

## Estrutura

```
src/reqreply/
  Message.java                  mensagem e (des)empacotamento
  RemoteRef.java                referência do servidor remoto
  ReqReplyClient.java           lado cliente do protocolo
  ReqReplyServer.java           lado servidor do protocolo
  RequestTimeoutException.java  erro de tempo esgotado
  BankService.java              aplicação de exemplo
  Server.java / Client.java     programas de linha de comando
test/reqreply/ProtocolTest.java testes automáticos
```

## Como testar

### 1. Requisito

JDK 17 ou superior. Confira com `javac -version`.

### 2. Compilar (na pasta raiz do projeto)

```bash
javac -encoding UTF-8 -d out src/reqreply/*.java test/reqreply/ProtocolTest.java
```

### 3. Testes automáticos

```bash
java -cp out reqreply.ProtocolTest
```

A última linha deve ser `TODOS OS TESTES PASSARAM`. As mensagens de
retransmissão que aparecem no meio são esperadas.

### 4. Teste manual (dois terminais)

Terminal 1:

```bash
java -cp out reqreply.Server 5000
```

Terminal 2:

```bash
java -cp out reqreply.Client localhost 5000 eco ola mundo
java -cp out reqreply.Client localhost 5000 soma 2 3 5
java -cp out reqreply.Client localhost 5000 depositar 100
java -cp out reqreply.Client localhost 5000 saldo
```

Respostas esperadas: `ola mundo`, `10`, `100`, `100`.
Encerre o servidor com `Ctrl+C`. O saldo fica só em memória.

### 5. Cenários de falha

Reinicie o servidor antes de cada cenário.

**Resposta perdida.** Servidor: `java -cp out reqreply.Server 5000 --perder 1`.
Cliente: `depositar 100` e depois `saldo`.
O cliente retransmite, o servidor reenvia a resposta do histórico e o saldo é
**100** (e não 200).

**Servidor lento.** Servidor: `java -cp out reqreply.Server 5000 --atraso 2500`.
Cliente: `depositar 50`.
O cliente retransmite durante a espera; as duplicatas são respondidas pelo
histórico, sem novo depósito.

**Servidor desligado.** Sem servidor, execute qualquer comando do cliente.
Após 5 tentativas aparece `Falha: Nenhuma resposta após 5 tentativas`.

### 6. Em duas máquinas

Rode o servidor em uma e, na outra, troque `localhost` pelo IP do servidor.
Libere a porta UDP 5000 no firewall da máquina servidora.

## Formato da mensagem

Os campos são gravados nesta ordem, com inteiros em big-endian:

| Campo | Tipo |
|---|---|
| messageType | int (0 = Request, 1 = Reply) |
| requestId | int |
| remoteReference | 1 byte (tamanho do IP), IP, int (porta), texto UTF (objeto) |
| operationId | int |
| arguments | int (tamanho), bytes |

Tamanho máximo: 8192 bytes.

## Documentação dos métodos

Os arquivos `.java` também trazem essas explicações em Javadoc.

### Message

| Método | O que faz | Como faz |
|---|---|---|
| `replyTo(request, result)` | Cria a resposta de uma requisição | Copia `requestId`, referência e operação; muda o tipo para Reply |
| `marshal()` | Converte a mensagem em bytes | Grava os campos com `DataOutputStream` e rejeita mais de 8 KB |
| `unmarshal(data, length)` | Converte bytes em mensagem | Lê na mesma ordem, validando tipo e tamanhos |

`Message` e `RemoteRef` são `record`s: os métodos de leitura dos campos
(`requestId()`, `address()` etc.) são gerados pelo Java e apenas devolvem o valor.

### ReqReplyClient

| Método | O que faz | Como faz |
|---|---|---|
| `ReqReplyClient()` | Cria cliente padrão | 1000 ms por tentativa, 5 tentativas |
| `ReqReplyClient(timeoutMillis, maxAttempts)` | Cria cliente configurável | Abre socket UDP e inicia o `requestId` pelo relógio |
| `doOperation(s, operationId, arguments)` | Invoca a operação remota e bloqueia até o resultado | Envia, espera e retransmite a mesma mensagem; lança `RequestTimeoutException` se desistir |
| `awaitReply(s, requestId)` | Espera a resposta certa | Descarta datagramas de outra origem, inválidos ou com outro `requestId` |
| `close()` | Libera o cliente | Fecha o socket |

### ReqReplyServer

| Método | O que faz | Como faz |
|---|---|---|
| `ReqReplyServer(port)` | Cria o servidor | Abre um socket UDP na porta |
| `getRequest()` | Devolve a próxima requisição nova | Recebe, valida e consulta o histórico; duplicata recebe a resposta guardada e requisição antiga é descartada |
| `sendReply(reply, clientHost, clientPort)` | Envia a resposta | Guarda no histórico (uma por cliente) e envia o datagrama |
| `getClientHost()` / `getClientPort()` | Informam quem fez a última requisição | Devolvem o que `getRequest` guardou |
| `getPort()` | Informa a porta do servidor | Consulta o socket |
| `dropNextReplies(count)` | Simula perda de respostas (teste) | Contador consumido por `sendReply` |
| `send(data, host, port)` | Envia um datagrama | Monta um `DatagramPacket` |
| `purgeHistory()` | Limpa o histórico | Remove entradas com mais de 60 s |
| `close()` | Libera o servidor | Fecha o socket |

### BankService (aplicação de exemplo)

| Método | O que faz | Como faz |
|---|---|---|
| `execute(operationId, arguments)` | Despacha a operação (1 eco, 2 soma, 3 depositar, 4 saldo) | `switch` sobre o número; erros viram resposta `ERRO:` |
| `sum(input)` | Soma inteiros | Separa por espaços e acumula |
| `deposit(amount)` | Deposita (não idempotente) | Valida e soma ao saldo |

### RequestTimeoutException, Server e Client

| Método | O que faz | Como faz |
|---|---|---|
| `RequestTimeoutException(message)` | Sinaliza que não houve resposta | Estende `IOException` |
| `Server.main(args)` | Executa o servidor | Laço: `getRequest`, executa, `sendReply` |
| `Client.main(args)` | Executa uma operação pela linha de comando | Traduz o nome da operação e chama `doOperation` |

## Decisões e limitações

- **UDP**: como no livro, a confiabilidade fica a cargo do próprio protocolo.
- **Adaptação da Figura 5.3**: como `getRequest` devolve apenas `byte[]`, o
  endereço do cliente é obtido por `getClientHost()` e `getClientPort()`.
- O histórico guarda só a última resposta de cada cliente, pois cada cliente faz
  uma requisição por vez.
- O servidor atende uma requisição por vez.
- Não há autenticação nem criptografia.
