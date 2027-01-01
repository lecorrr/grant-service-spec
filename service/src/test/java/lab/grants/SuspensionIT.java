package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import lab.grants.rules.Kyiv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class SuspensionIT extends FullService {
    @Test
    @DisplayName("AC-09.1 The applicant learns of every defect, the last day to correct it and how to appeal")
    void defectsAreExplained() {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        JsonNode review = Samples.suspend("HEAD", "EQUIPMENT");
        review(filed, review);
        // The twentieth day is a Sunday.
        String correctBy = monday.plusDays(21).toString();

        JsonNode card = card(filed);

        assertThat(card.path("status").asString()).isEqualTo("SUSPENDED");
        assertThat(card.path("defects")).isEqualTo(review.path("defects"));
        assertThat(card.path("next").path("actor").asString()).isEqualTo("APPLICANT");
        assertThat(card.path("next").path("by").asString()).isEqualTo(correctBy);
        JsonNode message = card.path("messages").path(0);
        assertThat(message.path("actBy").asString()).isEqualTo(correctBy);
        assertThat(message.path("text").asString())
                .contains(
                        filed.number(), "Що не так: HEAD", "Яку вимогу порушено: EQUIPMENT", "Як виправити: EQUIPMENT")
                .contains("скаргу до комісії агенції");
    }

    @Test
    @DisplayName(
            "AC-09.2 AC-09.3 A corrected application is checked again, keeps its date and gets the days of the pause")
    void correctionStartsTheCheckAgain() {
        nextMonday();
        Filed filed = inReview();
        forwardTo(today().plusDays(3));
        review(filed, Samples.suspend("BUILDING"));
        forwardTo(today().plusDays(6));
        ObjectNode corrected = Samples.application(today());
        corrected.withObject("/building").put("floors", 5);

        Client.Answer answer = client.post(filed.path() + "/corrections", filed.token(), corrected);

        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.json().path("number").asString()).isEqualTo(filed.number());
        assertThat(answer.json().path("registeredOn").asString())
                .isEqualTo(filed.registeredOn().toString());
        assertThat(answer.json().path("decideBy").asString())
                .isEqualTo(filed.decideBy().plusDays(6).toString());
        awaitStatus(filed, "IN_REVIEW");
        assertThat(questionsAbout(filed)).hasSize(4);
        JsonNode file = caseFile(filed);
        assertThat(file.path("data")).isEqualTo(corrected);
        assertThat(file.path("calculation").path("amount").asString()).isEqualTo("242500.00");
    }

    @Test
    @DisplayName("AC-09.3 AC-10.4 Two pauses and a hearing between them add up, and no weekend comes on top of them")
    void pausesAndAHearingAddUp() {
        nextMonday();
        Filed filed = inReview();
        // Alone, these three days would end on a Saturday and move the term to the Monday after.
        correctAfter(3, filed, "BUILDING");
        review(filed, Samples.refuse("NOT_ACTIVE"));
        accepted(client.post(
                filed.path() + "/explanations", filed.token(), Samples.explanation("Запис у реєстрі вже виправлено.")));

        correctAfter(2, filed, "MEETING");

        assertThat(card(filed).path("decideBy").asString())
                .isEqualTo(filed.registeredOn().plusDays(30 + 3 + 15 + 2).toString());
    }

    @Test
    @DisplayName(
            "AC-09.4 AC-25.2 The Monday after the twentieth day is still in time, and then the application is closed")
    void termEndsAtMidnight() {
        LocalDate lastDay = nextMonday().plusDays(21);
        Filed inTime = inReview();
        Filed late = inReview();
        review(inTime, Samples.suspend("CONTACT"));
        review(late, Samples.suspend("CONTACT"));

        clock.forward(Duration.between(clock.instant(), Kyiv.endOf(lastDay).minusSeconds(30)));
        accepted(client.post(inTime.path() + "/corrections", inTime.token(), Samples.application(today())));
        assertThat(status(late)).isEqualTo("SUSPENDED");
        clock.forward(Duration.ofSeconds(31));

        awaitStatus(late, "CLOSED");
        awaitStatus(inTime, "IN_REVIEW");
        refused(
                client.post(late.path() + "/corrections", late.token(), Samples.application(today())),
                409,
                "WRONG_STATUS");
        assertThat(card(late).path("messages").path(0).path("text").asString()).contains("закрито", "нову заяву");
    }

    @Test
    @DisplayName("AC-09.5 The same defect does not stop the clock twice, another one does")
    void sameDefectOnlyOnce() {
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        accepted(client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())));
        awaitStatus(filed, "IN_REVIEW");

        Client.Answer again =
                client.post(filed.path() + "/reviews", client.staff("kindrat"), Samples.suspend("MEETING", "CONTACT"));

        refused(again, 422, "VALIDATION_FAILED");
        assertThat(texts(again.json().path("errors"), "field")).containsExactly("defects[1].code");
        assertThat(texts(again.json().path("errors"), "code")).containsExactly("NOT_ALLOWED");
        review(filed, Samples.suspend("MEETING"));
        assertThat(status(filed)).isEqualTo("SUSPENDED");
    }

    @Test
    @DisplayName("AC-09.6 Only a suspended application can be corrected")
    void nothingElseCanBeCorrected() {
        Filed filed = inReview();

        refused(
                client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())),
                409,
                "WRONG_STATUS");
    }

    @Test
    void correctionIsValidatedLikeAnApplication() {
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        ObjectNode bad = Samples.application(today());
        bad.withObject("/contact").put("phone", "none");

        refused(client.post(filed.path() + "/corrections", filed.token(), bad), 422, "VALIDATION_FAILED");
        assertThat(status(filed)).isEqualTo("SUSPENDED");
    }

    private void correctAfter(int days, Filed filed, String defect) {
        review(filed, Samples.suspend(defect));
        forwardTo(today().plusDays(days));
        accepted(client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())));
        awaitStatus(filed, "IN_REVIEW");
    }
}
