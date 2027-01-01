package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.Map;
import lab.registers.Mode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.operaton.bpm.engine.RepositoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class RulesInForceIT extends FullService {
    @Autowired
    RepositoryService engine;

    /** The programme pays 1 % from now on, and one application is already on its way. */
    @Test
    void applicationIsJudgedByTheTablesItBeganWith() throws IOException {
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitPauseAfter(1, filed);
        String table = new ClassPathResource("processes/grant-amount.dmn").getContentAsString(StandardCharsets.UTF_8);
        String deployment = engine.createDeployment()
                .addString("processes/grant-amount.dmn", table.replace("<text>70</text>", "<text>1</text>"))
                .deploy()
                .getId();

        try {
            REGISTERS.edr().set(Mode.UP);
            clock.forward(Duration.ofMinutes(15));
            awaitStatus(filed, "IN_REVIEW");
        } finally {
            engine.deleteDeployment(deployment, true);
        }

        assertThat(caseFile(filed).path("calculation").path("sharePercent").asInt())
                .isEqualTo(70);
    }

    /** In a service of its own, because its calendar begins on the first of February 2027, whatever day it is. */
    @Test
    @DisplayName(
            "AC-23.6 AC-24.1 AC-24.2 AC-24.3 An application has the edition of the day of its registration for ever")
    void everyApplicationHasTheEditionOfItsDay() throws SQLException {
        String database = FullService.emptyDatabase("editions");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        try (OwnService service = OwnService.start(database, Map.of())) {
            Client client = service.client();
            String newcomer = client.association(Samples.association().code());
            ObjectNode twoBuildings = Samples.application(LocalDate.of(2027, 1, 15), 2);
            service.forward(27);
            Applicant lastDay = Applicant.file(service, Samples.association(), withoutGenerator());
            takesOneBuilding(client.submitInVersion2(newcomer, twoBuildings));
            service.forward(1);
            Applicant firstDay = Applicant.file(service, Samples.association(), withoutGenerator());
            accepted(client.submitInVersion2(newcomer, twoBuildings));
            firstDay.awaitStatus("IN_REVIEW");
            lastDay.awaitStatus("IN_REVIEW");
            lastDay.review(Samples.suspend("EQUIPMENT"));

            takesOneBuilding(client.post(lastDay.pathInVersion2() + "/corrections", lastDay.token(), twoBuildings));
            lastDay.post("/corrections", withoutGenerator());

            lastDay.awaitStatus("IN_REVIEW");
            assertThat(calculation(lastDay)).isEqualTo("2026-01-01: 70 % up to 600000.00");
            assertThat(calculation(firstDay)).isEqualTo("2027-03-01: 80 % up to 700000.00");
        }
    }

    private static void takesOneBuilding(Client.Answer answer) {
        refused(answer, 422, "VALIDATION_FAILED");
        assertThat(texts(answer.json().path("errors"), "field")).containsExactly("buildings");
        assertThat(texts(answer.json().path("errors"), "message"))
                .containsExactly("За порядком, який діє для цієї заяви, будинків має бути не більше ніж 1");
    }

    private static ObjectNode withoutGenerator() {
        ObjectNode application = Samples.application(LocalDate.of(2027, 1, 15));
        ((ObjectNode) application.path("equipment").path(0)).put("kind", "INVERTER");
        return application;
    }

    private static String calculation(Applicant applicant) {
        JsonNode calculation =
                applicant.caseInVersion2().path("buildings").path(0).path("calculation");
        return "%s: %s %% up to %s"
                .formatted(
                        calculation.path("edition").asString(),
                        calculation.path("sharePercent").asInt(),
                        calculation.path("cap").asString());
    }
}
