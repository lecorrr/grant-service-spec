package lab.registers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** The register over HTTP. POST / takes SOAP messages, PUT /stand/edr/{mode} breaks it and repairs it. */
public final class Registers implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(Registers.class.getName());

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Edr edr;
    private final AtomicInteger requests = new AtomicInteger();
    private volatile Mode mode = Mode.UP;

    public Registers(InetSocketAddress address, String token, List<Subject> subjects) {
        edr = new Edr(token, subjects);
        try {
            server = HttpServer.create(address, 0);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot listen on " + address, e);
        }
        server.setExecutor(threads);
        server.createContext("/", this::message);
        server.createContext("/stand/edr/", this::changeMode);
        server.createContext("/health", exchange -> reply(exchange, 200, "text/plain", "up"));
        server.start();
    }

    public static void main(String[] args) {
        String token = System.getenv("EDR_TOKEN");
        if (token == null || token.isBlank()) {
            throw new IllegalStateException("EDR_TOKEN is not set");
        }
        Registers registers = new Registers(new InetSocketAddress(8421), token, StandSubjects.all());
        Runtime.getRuntime().addShutdownHook(new Thread(registers::close));
        LOG.log(System.Logger.Level.INFO, "ЄДР answers at {0}", registers.address());
    }

    public URI address() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    public void set(Mode next) {
        mode = next;
    }

    public void put(Subject subject) {
        edr.put(subject);
    }

    /** How many messages came in, answered or not. */
    public int requests() {
        return requests.get();
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }

    private void message(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestMethod().equals("POST")
                || !exchange.getRequestURI().getPath().equals("/")) {
            reply(exchange, 404, "text/plain", "POST / takes SOAP messages");
            return;
        }
        requests.incrementAndGet();
        switch (mode) {
            case UP -> reply(exchange, 200, "text/xml", edr.answer(exchange.getRequestBody()));
            case FAULT ->
                reply(
                        exchange,
                        500,
                        "text/xml",
                        Edr.fault(
                                "Server.ServerProxy.ServiceFailed.HttpError",
                                "Server responded with error 503: Service Unavailable"));
            // Neither answered nor closed: the client's own time limit has to end it.
            case SILENT -> exchange.getRequestBody().readAllBytes();
            case GARBAGE -> reply(exchange, 200, "text/html", "<html><body>Ведуться технічні роботи<br></body></html>");
            case FOREIGN ->
                reply(
                        exchange,
                        200,
                        "text/xml",
                        Edr.envelope(
                                UUID.randomUUID().toString(),
                                "<tns:SearchSubjectsResponse><tns:SubjectList/></tns:SearchSubjectsResponse>"));
        }
    }

    private void changeMode(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        for (Mode known : Mode.values()) {
            if (exchange.getRequestMethod().equals("PUT") && known.name().equalsIgnoreCase(name)) {
                set(known);
                reply(exchange, 200, "text/plain", name);
                return;
            }
        }
        reply(exchange, 404, "text/plain", "PUT /stand/edr/ with one of " + List.of(Mode.values()));
    }

    private static void reply(HttpExchange exchange, int status, String type, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", type + "; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
