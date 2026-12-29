package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class DecisionIT extends FullService {
    @Test
    @DisplayName(
            "AC-11.1 AC-13.1 Until the head confirms, the applicant sees neither amount nor review; then all of it")
    void approvalIsVisibleOnceConfirmed() {
        Filed filed = awaitingDecision();
        String before = card(filed).toString();
        assertThat(before)
                .contains("AWAITING_DECISION")
                .doesNotContain("339500", "APPROVE\"", "Висновок", "decision\"");

        decide(filed, Samples.CONFIRM);

        JsonNode card = card(filed);
        JsonNode decision = card.path("decision");
        assertThat(card.path("status").asString()).isEqualTo("APPROVED");
        assertThat(decision.path("number").asString()).matches("Р-\\d{4}-\\d{6}");
        assertThat(decision.path("decidedOn").asString()).isEqualTo(today().toString());
        assertThat(decision.path("outcome").asString()).isEqualTo("APPROVED");
        assertThat(decision.path("amount").asString()).isEqualTo("339500.00");
        assertThat(decision.path("howToAppeal").asString()).contains("30 календарних днів", "суду");
        assertThat(card.path("messages").path(0).path("text").asString()).contains("погодити кошти");
    }

    @Test
    @DisplayName(
            "AC-13.1 AC-07.2 A refusal names its ground and how to appeal, and leaves the way open for a new application")
    void refusalNamesItsGround() {
        Filed filed = inReview();
        review(filed, Samples.refuse("FALSE_DATA"));
        accepted(client.post(
                filed.path() + "/explanations", filed.token(), Samples.explanation("Помилка в кошторисі.")));
        review(filed, Samples.refuse("FALSE_DATA"));

        decide(filed, Samples.CONFIRM);

        JsonNode decision = card(filed).path("decision");
        assertThat(decision.path("outcome").asString()).isEqualTo("REFUSED");
        assertThat(decision.has("amount")).isFalse();
        assertThat(decision.path("refusalGround"))
                .isEqualTo(Samples.refuse("FALSE_DATA").path("refusalGround"));
        assertThat(card(filed).path("messages").path(0).path("text").asString())
                .contains("відмовити", "Чому відмовляємо: FALSE_DATA", "скаргу до комісії агенції");
        assertThat(client.submit(filed.token(), Samples.application(today())).status())
                .isEqualTo(201);
    }

    @Test
    @DisplayName("AC-11.2 Whoever reviewed the application can neither confirm nor return it, even as the acting head")
    void nobodyConfirmsTheirOwnReview() {
        Filed filed = inReview();
        String kindrat = client.staff("kindrat");
        accepted(client.post(filed.path() + "/reviews", kindrat, Samples.APPROVE));

        refused(client.post(filed.path() + "/decisions", kindrat, Samples.CONFIRM), 403, "REVIEWER_CANNOT_CONFIRM");
        refused(
                client.post(filed.path() + "/decisions", kindrat, Samples.returned("Подивіться ще раз.")),
                403,
                "REVIEWER_CANNOT_CONFIRM");
        assertThat(status(filed)).isEqualTo("AWAITING_DECISION");
        decide(filed, Samples.CONFIRM);
    }

    @Test
    void earlierReviewCountsAsWell() {
        Filed filed = inReview();
        String kindrat = client.staff("kindrat");
        accepted(client.post(filed.path() + "/reviews", kindrat, Samples.APPROVE));
        decide(filed, Samples.returned("Перевірте кошторис."));
        review(filed, Samples.APPROVE);

        refused(client.post(filed.path() + "/decisions", kindrat, Samples.CONFIRM), 403, "REVIEWER_CANNOT_CONFIRM");
    }

    @Test
    @DisplayName("AC-11.3 The head returns an application with a remark, and the specialist reviews it again")
    void headReturnsWithARemark() {
        Filed filed = awaitingDecision();
        Client.Answer silent =
                client.post(filed.path() + "/decisions", client.staff("verbytskyi"), "{\"outcome\": \"RETURN\"}");
        refused(silent, 422, "VALIDATION_FAILED");
        assertThat(texts(silent.json().path("errors"), "field")).containsExactly("comment");

        decide(filed, Samples.returned("Перевірте кошторис."));

        assertThat(status(filed)).isEqualTo("IN_REVIEW");
        assertThat(texts(caseFile(filed).path("history"), "comment")).last().isEqualTo("Перевірте кошторис.");
        assertThat(card(filed).toString()).doesNotContain("Перевірте кошторис.");
        review(filed, Samples.APPROVE);
        decide(filed, Samples.CONFIRM);
        assertThat(status(filed)).isEqualTo("APPROVED");
    }

    @Test
    void remarkWithoutAReturnIsNotLostSilently() {
        Filed filed = awaitingDecision();

        refused(
                client.post(
                        filed.path() + "/decisions",
                        client.staff("verbytskyi"),
                        "{\"outcome\": \"CONFIRM\", \"comment\": \"Погоджую, але востаннє.\"}"),
                422,
                "VALIDATION_FAILED");
    }

    @Test
    @DisplayName("AC-13.2 A decision is made once")
    void decisionIsFinal() {
        Filed filed = awaitingDecision();
        decide(filed, Samples.CONFIRM);
        JsonNode decision = card(filed).path("decision");
        String head = client.staff("verbytskyi");

        refused(client.post(filed.path() + "/decisions", head, Samples.CONFIRM), 409, "WRONG_STATUS");
        refused(client.post(filed.path() + "/decisions", head, Samples.returned("Передумав.")), 409, "WRONG_STATUS");
        refused(
                client.post(filed.path() + "/reviews", client.staff("ilnytskyi"), Samples.refuse("FALSE_DATA")),
                409,
                "WRONG_STATUS");
        assertThat(card(filed).path("decision")).isEqualTo(decision);
    }
}
