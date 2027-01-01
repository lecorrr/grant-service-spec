package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ApplicantViewIT extends FullService {
    @Test
    @DisplayName(
            "AC-14.1 AC-14.3 In every state the applicant sees who acts next and until when, and is told what matters")
    void everyStateSaysWhatIsNext() {
        LocalDate monday = nextMonday();
        Filed filed = file(Samples.association(), Samples.application(monday));
        LocalDate decideBy = filed.decideBy();
        awaitStatus(filed, "IN_REVIEW");
        assertThat(next(filed)).isEqualTo("На розгляді: AGENCY " + decideBy);

        review(filed, Samples.suspend("CONTACT"));
        assertThat(next(filed)).isEqualTo("Без руху: APPLICANT " + monday.plusDays(21));
        accepted(client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())));
        awaitStatus(filed, "IN_REVIEW");

        review(filed, Samples.refuse("NOT_ACTIVE"));
        assertThat(next(filed)).isEqualTo("Запрошено пояснити: APPLICANT " + monday.plusDays(14));
        accepted(client.post(
                filed.path() + "/explanations", filed.token(), Samples.explanation("Ми діємо, ось виписка.")));

        review(filed, Samples.APPROVE);
        assertThat(next(filed)).isEqualTo("На затвердженні: AGENCY " + decideBy.plusDays(15));
        decide(filed, Samples.CONFIRM);
        assertThat(next(filed)).isEqualTo("Кошти погоджено: NOBODY ");

        assertThat(messages(filed)).containsExactly("рішення", "намір відмовити", "без руху", "зареєстровано");
    }

    @Test
    @DisplayName("AC-14.2 Somebody else's application looks like one that does not exist")
    void othersApplicationDoesNotExist() {
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        String stranger = client.association(Samples.association().code());
        String nowhere = "/api/v1/applications/" + UUID.randomUUID();

        assertSame(client.get(filed.path(), stranger), client.get(nowhere, stranger));
        assertSame(
                client.post(filed.path() + "/corrections", stranger, Samples.application(today())),
                client.post(nowhere + "/corrections", stranger, Samples.application(today())));
        assertSame(
                client.post(filed.path() + "/explanations", stranger, Samples.explanation("Це не моя заява.")),
                client.post(nowhere + "/explanations", stranger, Samples.explanation("Це не моя заява.")));
        assertSame(
                client.post(filed.pathInVersion2() + "/withdrawal", stranger, ""),
                client.post(nowhere.replace("/v1/", "/v2/") + "/withdrawal", stranger, ""));
        refused(client.get("/api/v1/applications/1", stranger), 404, "APPLICATION_NOT_FOUND");
        assertThat(client.get("/api/v1/applications", stranger)
                        .json()
                        .path("items")
                        .isEmpty())
                .isTrue();
        assertThat(status(filed)).isEqualTo("SUSPENDED");
    }

    private static void assertSame(Client.Answer others, Client.Answer missing) {
        refused(others, 404, "APPLICATION_NOT_FOUND");
        assertThat(others.response().body()).isEqualTo(missing.response().body());
    }

    private String next(Filed filed) {
        JsonNode card = card(filed);
        JsonNode next = card.path("next");
        assertThat(next.path("text").asString()).isNotBlank();
        return "%s: %s %s"
                .formatted(
                        card.path("statusText").asString(),
                        next.path("actor").asString(),
                        next.path("by").asString(""));
    }

    /** What each message is about, the newest first. */
    private List<String> messages(Filed filed) {
        List<String> subjects = List.of("рішення Р-", "намір відмовити", "без руху", "зареєстровано");
        return texts(card(filed).path("messages"), "text").stream()
                .map(text ->
                        subjects.stream().filter(text::contains).findFirst().orElse(text))
                .map(subject -> subject.replace(" Р-", ""))
                .toList();
    }
}
