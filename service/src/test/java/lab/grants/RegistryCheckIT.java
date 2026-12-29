package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import lab.registers.Mode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class RegistryCheckIT extends FullService {

    @Test
    @DisplayName(
            "AC-05.1 AC-05.3 AC-05.2 A silent register keeps nobody from filing, and is asked again after 15 minutes")
    void silentRegisterIsAskedAgain() {
        REGISTERS.set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitUnavailableChecks(filed, 1);

        JsonNode next = card(filed).path("next");
        assertThat(next.path("actor").asString()).isEqualTo("REGISTRY");
        assertThat(next.path("text").asString()).isEqualTo("Чекаємо на відповідь ЄДР. Від вас нічого не потрібно.");

        clock.forward(Duration.ofMinutes(14));
        await().during(Duration.ofMillis(1500))
                .until(() -> questionsAbout(filed).size() == 1);
        clock.forward(Duration.ofMinutes(1));
        awaitUnavailableChecks(filed, 2);
    }

    @Test
    @DisplayName(
            "AC-16.1 A question is written down before it is asked: when, about which application, with which identifier")
    void questionIsWrittenDownFirst() {
        REGISTERS.set(Mode.SILENT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().pollInterval(Duration.ofMillis(10))
                .until(() -> !questionsAbout(filed).isEmpty());

        assertThat(questionsAbout(filed)).containsExactly("SearchSubjects, not finished");
        awaitUnavailableChecks(filed, 1);
        assertThat(questionsAbout(filed)).containsExactly("SearchSubjects, no answer in time");
    }

    private void awaitUnavailableChecks(Filed filed, int number) {
        await().until(() ->
                db.sql("""
                                select count(*) from registry_checks c join applications a on a.id = c.application_id
                                where a.number = :number and c.outcome = 'UNAVAILABLE'""").param("number", filed.number()).query(Integer.class).single() == number);
    }
}
