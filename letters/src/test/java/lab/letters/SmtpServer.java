package lab.letters;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import org.jspecify.annotations.Nullable;

/** A mail server that behaves until it is told to answer a command in another way. */
final class SmtpServer implements AutoCloseable {
    /** Instead of an answer. */
    static final String HANG_UP = "";

    /** Until it is told to answer. */
    static final String SILENCE = "...";

    /** Not commands, but it can answer to them: a new connection, and the dot after the last line of a letter. */
    static final String CONNECTION = "CONNECTION";

    static final String END = ".";

    record Mail(Instant at, String from, String to, String content) {}

    private static final Map<String, String> POLITE = Map.of(
            CONNECTION,
            "220 mail.example.com",
            "MAIL",
            "250 2.1.0 Ok",
            "RCPT",
            "250 2.1.5 Ok",
            "DATA",
            "354 Go on",
            END,
            "250 2.0.0 Ok",
            "STARTTLS",
            "220 2.0.0 Ready",
            "AUTH",
            "235 2.7.0 Ok",
            "RSET",
            "250 2.0.0 Ok",
            "QUIT",
            "221 2.0.0 Bye");

    private final ServerSocket socket;
    private final @Nullable SSLContext tls;
    private final Map<String, String> answers = new ConcurrentHashMap<>();
    private final List<Mail> mails = new CopyOnWriteArrayList<>();
    private final List<String> commands = new CopyOnWriteArrayList<>();

    SmtpServer() {
        this(null);
    }

    SmtpServer(@Nullable SSLContext tls) {
        this.tls = tls;
        try {
            socket = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Thread.startVirtualThread(this::listen);
    }

    int port() {
        return socket.getLocalPort();
    }

    synchronized void answer(String command, String reply) {
        answers.put(command, reply);
        notifyAll();
    }

    synchronized void behaveAgain() {
        answers.clear();
        notifyAll();
    }

    private synchronized String answerTo(String command) {
        while (SILENCE.equals(answers.get(command))) {
            try {
                wait();
            } catch (InterruptedException e) {
                return HANG_UP;
            }
        }
        return answers.getOrDefault(command, POLITE.getOrDefault(command, "500 5.5.1 What?"));
    }

    /** All that it has got to the last line, whatever it has answered to that. */
    List<Mail> mails() {
        return mails;
    }

    List<String> commands() {
        return commands;
    }

    @Override
    public void close() {
        try {
            socket.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void listen() {
        try {
            while (!socket.isClosed()) {
                Socket client = socket.accept();
                Thread.startVirtualThread(() -> talk(client));
            }
        } catch (SocketException e) {
            // Closed.
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private void talk(Socket client) {
        try (client) {
            new Conversation(client).run();
        } catch (IOException e) {
            // The other side has hung up.
        }
    }

    private final class Conversation {
        private Socket client;
        private BufferedReader in;
        private String from = "";
        private String to = "";

        Conversation(Socket client) throws IOException {
            this.client = client;
            in = reader();
        }

        void run() throws IOException {
            boolean goOn = reply(CONNECTION);
            while (goOn) {
                String line = in.readLine();
                goOn = line != null && obey(line);
            }
        }

        private boolean obey(String line) throws IOException {
            commands.add(line);
            String command = line.split("[ :]", 2)[0].toUpperCase(Locale.ROOT);
            switch (command) {
                case "EHLO" -> {
                    String features =
                            tls == null ? "" : client instanceof SSLSocket ? "250-AUTH PLAIN\r\n" : "250-STARTTLS\r\n";
                    return say("250-mail.example.com\r\n" + features + "250 8BITMIME");
                }
                case "MAIL" -> from = line;
                case "RCPT" -> to = line;
                default -> {}
            }
            if (!reply(command)) {
                return false;
            }
            if (command.equals("DATA") && !answers.containsKey("DATA")) {
                mails.add(new Mail(Instant.now(), from, to, content()));
                return reply(END);
            }
            if (command.equals("STARTTLS")) {
                client = encrypted();
                in = reader();
            }
            return !command.equals("QUIT");
        }

        private String content() throws IOException {
            StringBuilder content = new StringBuilder();
            for (String line = in.readLine(); !".".equals(line); line = in.readLine()) {
                if (line == null) {
                    throw new IOException("Gone in the middle of a letter");
                }
                content.append(line.startsWith(".") ? line.substring(1) : line).append("\r\n");
            }
            return content.toString();
        }

        private Socket encrypted() throws IOException {
            SSLSocket encrypted = (SSLSocket) tls.getSocketFactory().createSocket(client, null, client.getPort(), true);
            encrypted.setUseClientMode(false);
            return encrypted;
        }

        private boolean reply(String command) throws IOException {
            return say(answerTo(command));
        }

        private boolean say(String reply) throws IOException {
            if (reply.equals(HANG_UP)) {
                return false;
            }
            client.getOutputStream().write((reply + "\r\n").getBytes(StandardCharsets.UTF_8));
            return true;
        }

        private BufferedReader reader() throws IOException {
            return new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8));
        }
    }
}
