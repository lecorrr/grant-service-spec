package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** The law sets the agency days of its own to write to the applicant. */
class NoticeDaysIT extends FullService {
    private static final String TOO_LATE = "Про недоліки закон велів написати не пізніше";

    @Test
    @DisplayName("AC-09.7 AC-10.6 The queue and the case say by which day the specialist has to write")
    void specialistSeesTheDays() {
        LocalDate monday = nextMonday();
        Filed filed = inReview();

        assertThat(List.of(caseInVersion2(filed), workItem(filed))).allSatisfy(shown -> {
            assertThat(shown.path("suspendBy").asString())
                    .isEqualTo(monday.plusDays(3).toString());
            // The term ends on a Wednesday, and there is a weekend in the three working days before it.
            assertThat(shown.path("inviteBy").asString())
                    .isEqualTo(filed.decideBy().minusDays(5).toString());
        });
        review(filed, Samples.refuse("NOT_ACTIVE"));
        assertThat(caseInVersion2(filed).has("suspendBy")).isFalse();
        accepted(client.post(filed.path() + "/explanations", filed.token(), Samples.explanation("Об'єднання діє.")));
        assertThat(List.of(caseInVersion2(filed), workItem(filed)))
                .allSatisfy(shown -> assertThat(shown.has("inviteBy")).isFalse());
    }

    @Test
    @DisplayName(
            "AC-09.7 A correction has three working days of its own, and a late notice is late in the history, too")
    void everyCorrectionIsReceivedAnew() {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        forwardTo(monday.plusDays(3));
        Filed inTime = inReview();
        review(inTime, Samples.suspend("CONTACT"));
        forwardTo(monday.plusDays(4));
        review(filed, Samples.suspend("CONTACT"));
        assertThat(lateNotices(filed)).hasSize(1);

        accepted(client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())));
        awaitStatus(filed, "IN_REVIEW");

        // From a Friday on.
        assertThat(caseInVersion2(filed).path("suspendBy").asString())
                .isEqualTo(monday.plusDays(9).toString());
        review(filed, Samples.suspend("MEETING"));
        assertThat(lateNotices(filed)).hasSize(1);
        assertThat(lateNotices(inTime)).isEmpty();
    }

    @Test
    @DisplayName(
            "AC-10.4 AC-10.6 An invitation extends the term while three working days are left, and a day later it does not")
    void lateInvitationExtendsNothing() {
        nextMonday();
        Filed inTime = inReview();
        Filed late = inReview();

        forwardTo(inTime.decideBy().minusDays(5));
        review(inTime, Samples.refuse("NOT_ACTIVE"));
        forwardTo(today().plusDays(1));
        review(late, Samples.refuse("NOT_ACTIVE"));

        assertThat(card(inTime).path("decideBy").asString())
                .isEqualTo(inTime.decideBy().plusDays(15).toString());
        JsonNode card = card(late);
        assertThat(card.path("status").asString()).isEqualTo("HEARING");
        assertThat(card.path("decideBy").asString()).isEqualTo(late.decideBy().toString());
        assertThat(card.path("messages").path(0).path("text").asString()).contains("тому може запізнитися");
        assertThat(texts(caseFile(late).path("history"), "text"))
                .last()
                .asString()
                .contains("Запрошення запізнилося, тому строк рішення не подовжено");
    }

    private JsonNode caseInVersion2(Filed filed) {
        return client.get(filed.pathInVersion2() + "/case", client.staff("ilnytskyi"))
                .json();
    }

    private JsonNode workItem(Filed filed) {
        return client.get("/api/v2/work-items?limit=100", client.staff("ilnytskyi"))
                .json()
                .path("items")
                .valueStream()
                .filter(item -> item.path("number").asString().equals(filed.number()))
                .findFirst()
                .orElseThrow();
    }

    private List<String> lateNotices(Filed filed) {
        return texts(caseFile(filed).path("history"), "text").stream()
                .filter(text -> text.startsWith(TOO_LATE))
                .toList();
    }
}
