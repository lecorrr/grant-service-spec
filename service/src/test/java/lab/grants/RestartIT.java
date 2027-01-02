package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Kills the service while it works, or tells it to stop, on a database of its own. */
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
        JsonNode application = Samples.application(LocalDate.of(2027, 1, 15));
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
            second.forward(1);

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

    /** Docker waits forty seconds, and then it kills. A long queue must not take them. */
    @Test
    @DisplayName("AC-N03.1 Told to stop, the service ends its question and leaves the others to the next start")
    void stoppedWithAQueue() throws SQLException {
        String database = FullService.emptyDatabase("stop");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        FullService.REGISTERS.edr().set(Mode.SILENT);
        try (OwnService service =
                OwnService.start(database, Map.of("BROKER", "localhost:1", "grants.edr.answer-timeout", "5s"))) {
            for (int i = 0; i < 4; i++) {
                String token =
                        service.client().association(Samples.association().code());
                FullService.accepted(service.client()
                        .submit(token, UUID.randomUUID().toString(), Samples.application(LocalDate.of(2027, 2, 1))));
            }
            await().until(() -> questionsIn(database) > 0);
            int waiting = waitingFor("edr-check", database);

            service.process().stop();
            service.process().exitValue();

            // One is asked now, and another one may begin before the service hears that it has to stop.
            assertThat(waitingFor("edr-check", database)).isPositive().isGreaterThanOrEqualTo(waiting - 2);
        }
    }

    /** Applications that have all their attempts left. */
    private static int waitingFor(String register, String database) throws SQLException {
        return number(
                "select count(*) from act_ru_ext_task where retries_ is null and topic_name_ = '" + register + "'",
                database);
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
        return number("select count(*) from registry_requests", database);
    }

    private static int number(String query, String database) throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery(query)) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
