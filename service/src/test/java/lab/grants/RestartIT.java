package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.http.HttpRequest.BodyPublishers;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import lab.grants.rules.Kyiv;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Kills the service while it works, on a database of its own. */
class RestartIT {
    private static final Map<String, String> SETTINGS = Map.of(
            // Away all the time. Only the letters wait for it.
            "BROKER", "localhost:1",
            // Long enough to be killed in the meantime.
            "grants.edr.answer-timeout", "60s");

    @AfterEach
    void repairTheRegister() {
        FullService.REGISTERS.edr().set(Mode.UP);
    }

    @Test
    @DisplayName(
            "AC-N03.1 Killed while the register is silent, the service goes on after a restart, and nothing doubles")
    void killedInTheMiddleOfAQuestion() throws SQLException {
        String database = FullService.emptyDatabase("restart");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        Subject association = Samples.association();
        JsonNode application = Samples.application(Kyiv.dayOf(Instant.now()));
        String key = UUID.randomUUID().toString();
        FullService.REGISTERS.edr().put(association);
        FullService.REGISTERS.buildings().put(Samples.building(application));
        FullService.REGISTERS.edr().set(Mode.SILENT);

        JsonNode receipt = submitAndKill(database, association, key, application);

        FullService.REGISTERS.edr().set(Mode.UP);
        try (OwnService second = OwnService.start(database, SETTINGS)) {
            Client client = second.client();
            String token = client.association(association.code());
            String path = "/api/v1/applications/" + receipt.path("id").asString();
            assertThat(client.get(path, token).json().path("status").asString()).isEqualTo("REGISTERED");
            // Until its time runs out, the question of the killed process is still taken for one that goes on.
            client.send(client.request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": 1}")));

            await().until(() -> client.get(path, token).json().path("status").asString(), "IN_REVIEW"::equals);
            assertThat(questionsIn(database)).isEqualTo(3);
            assertThat(client.submit(token, key, application).json().path("id")).isEqualTo(receipt.path("id"));
            assertThat(client.get("/api/v1/applications", token).json().path("items"))
                    .hasSize(1);
            assertThat(client.get(path, token).json().path("messages")).hasSize(1);
            JsonNode history =
                    client.get(path + "/case", client.staff("ilnytskyi")).json().path("history");
            assertThat(FullService.texts(history, "actor")).containsExactly("заявник", "система", "система");
        }
    }

    /** Killed with the question on its way to the register. */
    private static JsonNode submitAndKill(String database, Subject association, String key, JsonNode application) {
        int questions = FullService.REGISTERS.edr().requests();
        try (OwnService first = OwnService.start(database, SETTINGS)) {
            Client.Answer answer =
                    first.client().submit(first.client().association(association.code()), key, application);
            FullService.accepted(answer);
            await().until(() ->
                    questionsIn(database) == 1 && FullService.REGISTERS.edr().requests() > questions);
            return answer.json();
        }
    }

    private static int questionsIn(String database) throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery("select count(*) from registry_requests")) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
