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
        int port = freePort();
        Map<String, String> settings = new HashMap<>(FullService.serviceSettings(database));
        settings.put("server.port", Integer.toString(port));
        settings.put("spring.profiles.active", "stand");
        settings.putAll(changes);
        OwnProcess process = OwnProcess.start(GrantServiceApplication.class, settings);
        Client client = new Client(port);
        await().atMost(Duration.ofMinutes(1))
                .failFast("The service has stopped", () -> !process.isAlive())
                .ignoreException(UncheckedIOException.class)
                .until(() ->
                        client.send(client.request("/actuator/health/readiness").GET())
                                        .status()
                                == 200);
        return new OwnService(process, client);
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
