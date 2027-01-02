package lab.grants;

import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.http.HttpRequest.BodyPublishers;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import lab.testkit.OwnProcess;

/** The service in a process of its own, for a test that kills it or gives it a database of its own. */
record OwnService(OwnProcess process, Client client) implements AutoCloseable {
    /** Returns when it is ready. */
    static OwnService start(String database, Map<String, String> changes) {
        OwnService service = begin(database, changes);
        service.awaitReadiness(200);
        return service;
    }

    static OwnService begin(String database, Map<String, String> changes) {
        int port = freePort();
        Map<String, String> settings = new HashMap<>(FullService.serviceSettings(database));
        settings.put("server.port", Integer.toString(port));
        settings.put("spring.profiles.active", "stand");
        settings.putAll(changes);
        return new OwnService(OwnProcess.start(GrantServiceApplication.class, settings), new Client(port));
    }

    /** 503 is a service that answers and has not finished what every start does. */
    void awaitReadiness(int status) {
        await().atMost(Duration.ofMinutes(1))
                .failFast("The service has stopped", () -> !process.isAlive())
                .ignoreException(UncheckedIOException.class)
                .until(() ->
                        client.send(client.request("/actuator/health/readiness").GET())
                                        .status()
                                == status);
    }

    /** The clock of the stand goes forward, and it never goes back. */
    void forward(int days) {
        FullService.accepted(client.send(
                client.request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": %d}".formatted(days)))));
    }

    @Override
    public void close() {
        process.close();
    }

    private static int freePort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
