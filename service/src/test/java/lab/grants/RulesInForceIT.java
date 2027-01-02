package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lab.registers.Mode;
import lab.registers.Subject;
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

    @Test
    @DisplayName(
            "AC-23.6 AC-24.1 AC-24.2 AC-24.3 An application has the edition of the day of its registration for ever")
    void everyApplicationHasTheEditionOfItsDay() throws SQLException {
        try (OwnService service = startedInFebruary("editions")) {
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

    /** Nobody can say whether the second one is not the first again, so both have to be before the specialist. */
    @Test
    @DisplayName(
            "AC-07.1 AC-23.5 AC-23.7 Since March an association may come back after an approval, if it says for what")
    void approvalIsNoLongerTheLastWord() throws SQLException {
        try (OwnService service = startedInFebruary("coming_back")) {
            Subject association = Samples.association();
            Client client = service.client();
            String token = client.association(association.code());
            REGISTERS.edr().put(association);
            ObjectNode unnamed = Samples.application(LocalDate.of(2027, 1, 15));
            unnamed.withObject("/building").remove("identifier");
            accepted(client.submit(token, unnamed));
            Applicant first = Applicant.of(service, association.code());
            first.awaitStatus("IN_REVIEW");
            first.review(Samples.APPROVE);
            first.decide(Samples.CONFIRM);
            ObjectNode named = Samples.application(LocalDate.of(2027, 1, 15), 1);
            refused(client.submitInVersion2(token, named), 409, "ACTIVE_APPLICATION_EXISTS");

            service.forward(28);

            assertThat(fields(client.submit(token, unnamed))).containsExactly("building.identifier");
            assertThat(fields(client.submitInVersion2(token, Samples.inVersion2(unnamed))))
                    .containsExactly("buildings[0].identifier");
            Client.Answer second = client.submitInVersion2(token, named);
            accepted(second);
            JsonNode file = client.get(
                            "/api/v2/applications/" + second.json().path("id").asString() + "/case",
                            client.staff("ilnytskyi"))
                    .json();
            JsonNode grant = file.at("/earlierGrants/0");
            assertThat(file.path("earlierGrants")).hasSize(1);
            assertThat(grant.path("number")).isEqualTo(first.card().path("number"));
            assertThat(grant.at("/building/address")).isEqualTo(unnamed.at("/building/address"));
            assertThat(grant.at("/building/amount").asString()).isEqualTo("339500.00");
            assertThat(grant.path("building").has("identifier")).isFalse();
            assertThat(first.caseInVersion2().path("earlierGrants")).isEmpty();
        }
    }

    /** Whatever day it is. There the calendar begins on the first of February 2027. */
    private static OwnService startedInFebruary(String name) throws SQLException {
        String database = FullService.emptyDatabase(name);
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        return OwnService.start(database, Map.of());
    }

    private static List<String> fields(Client.Answer answer) {
        refused(answer, 422, "VALIDATION_FAILED");
        return texts(answer.json().path("errors"), "field");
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
