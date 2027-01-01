package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class HearingIT extends FullService {
    private static final JsonNode EXPLANATION = Samples.explanation("Ми вже подали зміни до реєстру.");

    @Test
    @DisplayName(
            "AC-10.1 Before a refusal the applicant gets its ground and ten working days, and the head gets nothing yet")
    void applicantIsHeardFirst() {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        review(filed, Samples.refuse("NOT_ACTIVE"));
        String explainBy = monday.plusWeeks(2).toString();

        JsonNode card = card(filed);

        assertThat(card.path("status").asString()).isEqualTo("HEARING");
        assertThat(card.path("refusalGround"))
                .isEqualTo(Samples.refuse("NOT_ACTIVE").path("refusalGround"));
        assertThat(card.path("next").path("actor").asString()).isEqualTo("APPLICANT");
        assertThat(card.path("next").path("by").asString()).isEqualTo(explainBy);
        assertThat(card.path("messages").path(0).path("actBy").asString()).isEqualTo(explainBy);
        assertThat(card.path("messages").path(0).path("text").asString())
                .contains("Якщо їх не буде, агенція вирішить за тим, що вже є у справі.");
        refused(
                client.post(filed.path() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM),
                409,
                "WRONG_STATUS");
    }

    @Test
    @DisplayName("AC-10.2 An explanation brings the application back to the specialist, who can read it")
    void explanationReachesTheSpecialist() {
        Filed filed = inReview();
        review(filed, Samples.refuse("NOT_ACTIVE"));

        Client.Answer answer = client.post(filed.path() + "/explanations", filed.token(), EXPLANATION);

        assertThat(answer.status()).isEqualTo(204);
        assertThat(status(filed)).isEqualTo("IN_REVIEW");
        assertThat(caseFile(filed).path("explanation")).isEqualTo(EXPLANATION);
        refused(client.post(filed.path() + "/explanations", filed.token(), EXPLANATION), 409, "WRONG_STATUS");
    }

    @Test
    @DisplayName("AC-10.3 After ten silent working days the application goes back to the specialist, too")
    void silenceIsAnAnswer() {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        review(filed, Samples.refuse("NOT_ACTIVE"));

        forwardTo(monday.plusWeeks(2));
        assertThat(status(filed)).isEqualTo("HEARING");
        forwardTo(today().plusDays(1));

        awaitStatus(filed, "IN_REVIEW");
        assertThat(caseFile(filed).has("explanation")).isFalse();
        assertThat(texts(caseFile(filed).path("history"), "text"))
                .last()
                .isEqualTo("Строк для пояснень минув, заявник їх не надав.");
    }

    @Test
    @DisplayName("AC-10.4 AC-10.5 Another ground needs another hearing, but the term is extended only once")
    void anotherGroundIsAnotherHearing() {
        nextMonday();
        Filed filed = inReview();
        LocalDate extended = filed.decideBy().plusDays(15);

        review(filed, Samples.refuse("NOT_ACTIVE"));
        assertThat(card(filed).path("decideBy").asString()).isEqualTo(extended.toString());
        assertThat(card(filed).path("messages").path(0).path("text").asString())
                .contains("Рішення буде не пізніше", "строк подовжено");
        accepted(client.post(filed.path() + "/explanations", filed.token(), EXPLANATION));

        review(filed, Samples.refuse("EQUIPMENT_NOT_ELIGIBLE"));
        assertThat(status(filed)).isEqualTo("HEARING");
        assertThat(card(filed).path("decideBy").asString()).isEqualTo(extended.toString());
        assertThat(card(filed).path("messages").path(0).path("text").asString())
                .contains("Рішення, як і раніше, буде не пізніше")
                .doesNotContain("подовжено");
        accepted(client.post(filed.path() + "/explanations", filed.token(), EXPLANATION));

        review(filed, Samples.refuse("NOT_ACTIVE"));
        assertThat(status(filed)).isEqualTo("AWAITING_DECISION");
    }

    @Test
    void explanationHasToSaySomething() {
        Filed filed = inReview();
        review(filed, Samples.refuse("NOT_ACTIVE"));

        refused(
                client.post(filed.path() + "/explanations", filed.token(), Samples.explanation("Ні")),
                422,
                "VALIDATION_FAILED");
    }
}
