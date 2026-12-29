package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lab.grants.rules.Kyiv;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.JsonNode;

/** Runs the service as a process of its own, with a database of its own, to kill it like one. */
class RestartIT {
    @TempDir
    Path logs;

    private final List<Process> started = new ArrayList<>();

    @AfterEach
    void stopEverything() {
        started.forEach(Process::destroyForcibly);
        FullService.REGISTERS.set(Mode.UP);
    }

    @Test
    @DisplayName(
            "AC-N03.1 Killed while the register is silent, the service goes on after a restart, and nothing doubles")
    void killedInTheMiddleOfAQuestion() throws Exception {
        String database = FullService.emptyDatabase("restart");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        int port = freePort();
        Client client = new Client(port);
        Subject association = Samples.association();
        FullService.REGISTERS.put(association);
        FullService.REGISTERS.set(Mode.SILENT);
        int questions = FullService.REGISTERS.requests();
        String key = UUID.randomUUID().toString();
        JsonNode application = Samples.application(Kyiv.dayOf(Instant.now()));

        Process first = start(database, port, client);
        Client.Answer answer = client.submit(client.association(association.code()), key, application);
        assertThat(answer.status()).as(answer.response().body()).isEqualTo(201);
        JsonNode receipt = answer.json();
        await().until(() -> questionsIn(database) == 1 && FullService.REGISTERS.requests() > questions);
        first.destroyForcibly().waitFor();

        FullService.REGISTERS.set(Mode.UP);
        start(database, port, client);
        String token = client.association(association.code());
        String path = "/api/v1/applications/" + receipt.path("id").asString();
        assertThat(client.get(path, token).json().path("status").asString()).isEqualTo("REGISTERED");
        // Until its time runs out, the question of the killed process is still taken for one that goes on.
        client.send(client.request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": 1}")));

        await().until(() -> client.get(path, token).json().path("status").asString(), "IN_REVIEW"::equals);
        assertThat(questionsIn(database)).isEqualTo(3);
        assertThat(client.submit(token, key, application).json().path("id")).isEqualTo(receipt.path("id"));
        assertThat(client.get("/api/v1/applications", token)
                        .json()
                        .path("items")
                        .size())
                .isEqualTo(1);
        assertThat(client.get(path, token).json().path("messages").size()).isEqualTo(1);
        JsonNode history =
                client.get(path + "/case", client.staff("ilnytskyi")).json().path("history");
        assertThat(FullService.texts(history, "actor")).containsExactly("заявник", "система");
    }

    private Process start(String database, int port, Client client) throws IOException {
        Map<String, String> settings = new HashMap<>(FullService.serviceSettings(database));
        settings.put("server.port", Integer.toString(port));
        settings.put("spring.profiles.active", "stand");
        // Long enough to be killed in the meantime.
        settings.put("grants.edr.answer-timeout", "60s");
        List<String> command = new ArrayList<>(List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-cp",
                System.getProperty("java.class.path"),
                GrantServiceApplication.class.getName()));
        settings.forEach((name, value) -> command.add("--" + name + "=" + value));
        Process service = new ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectOutput(logs.resolve(started.size() + ".log").toFile())
                .start();
        started.add(service);
        await().atMost(Duration.ofMinutes(1))
                .failFast("The service has stopped", () -> !service.isAlive())
                .ignoreException(UncheckedIOException.class)
                .until(() ->
                        client.send(client.request("/actuator/health/readiness").GET())
                                        .status()
                                == 200);
        return service;
    }

    private static int questionsIn(String database) throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery("select count(*) from registry_requests")) {
            rows.next();
            return rows.getInt(1);
        }
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }
}
