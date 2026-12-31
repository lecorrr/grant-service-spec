package lab.registers;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The registers as a security server of Trembita shows them: ЄДР takes SOAP messages at POST /, the buildings register
 * answers GET /restapi. PUT /stand/edr/{mode} and PUT /stand/buildings/{mode} break them and repair them.
 */
public final class Registers implements AutoCloseable {
    private static final System.Logger LOG = System.getLogger(Registers.class.getName());

    private final HttpServer server;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final Edr edr;
    private final Buildings buildings;

    public Registers(InetSocketAddress address, String edrToken, List<Subject> subjects, List<Building> buildings) {
        edr = new Edr(edrToken, subjects);
        this.buildings = new Buildings(buildings);
        try {
            server = HttpServer.create(address, 0);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot listen on " + address, e);
        }
        server.setExecutor(threads);
        server.createContext("/", exchange -> take(exchange, "POST /", edr));
        server.createContext("/restapi", exchange -> take(exchange, "GET /restapi", this.buildings));
        server.createContext("/stand/edr/", exchange -> changeMode(exchange, edr));
        server.createContext("/stand/buildings/", exchange -> changeMode(exchange, this.buildings));
        server.createContext("/health", exchange -> Reply.text(200, "up").send(exchange));
        server.start();
    }

    public static void main(String[] args) {
        String edrToken = System.getenv("EDR_TOKEN");
        if (edrToken == null || edrToken.isBlank()) {
            throw new IllegalStateException("EDR_TOKEN is not set");
        }
        Registers registers =
                new Registers(new InetSocketAddress(8421), edrToken, StandSubjects.all(), StandBuildings.all());
        Runtime.getRuntime().addShutdownHook(new Thread(registers::close));
        LOG.log(System.Logger.Level.INFO, "The registers answer at {0}", registers.address());
    }

    public URI address() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
    }

    public Edr edr() {
        return edr;
    }

    public Buildings buildings() {
        return buildings;
    }

    @Override
    public void close() {
        server.stop(0);
        threads.shutdownNow();
    }

    private static void take(HttpExchange exchange, String expected, Register register) throws IOException {
        String asked =
                exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
        if (asked.equals(expected)) {
            register.take(exchange);
        } else {
            Reply.text(404, "Only " + expected + " is answered here").send(exchange);
        }
    }

    private static void changeMode(HttpExchange exchange, Register register) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String name = path.substring(path.lastIndexOf('/') + 1);
        for (Mode known : Mode.values()) {
            if (exchange.getRequestMethod().equals("PUT") && known.name().equalsIgnoreCase(name)) {
                register.set(known);
                Reply.text(200, name).send(exchange);
                return;
            }
        }
        Reply.text(404, "Only PUT with one of " + List.of(Mode.values())).send(exchange);
    }
}
