package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class HistoryIT extends FullService {
    @Test
    @DisplayName("AC-15.1 The case keeps every step in order: who, when and what")
    void everyStepIsKept() {
        Filed filed = inReview();
        ObjectNode review = (ObjectNode) Samples.suspend("CONTACT");
        review(filed, review.put("comment", "Телефон не відповідає."));
        accepted(client.post(
                filed.path() + "/corrections", filed.token(), card(filed).path("data")));
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.APPROVE);
        decide(filed, Samples.returned("Перевірте кошторис."));
        review(filed, Samples.APPROVE);
        decide(filed, Samples.CONFIRM);

        JsonNode history = caseFile(filed).path("history");

        assertThat(history.valueStream().map(HistoryIT::whoAndWhat))
                .containsExactly(
                        "заявник: Подано заяву.",
                        "система: ЄДР відповів, зауважень немає.",
                        "система: Реєстр будівель відповів, зауважень немає.",
                        "Тарас Ільницький: Висновок: залишити без руху. (Телефон не відповідає.)",
                        "система: Заявника повідомлено про недоліки.",
                        "заявник: Заяву виправлено.",
                        "система: ЄДР відповів, зауважень немає.",
                        "система: Реєстр будівель відповів, зауважень немає.",
                        "Тарас Ільницький: Висновок: погодити.",
                        "Роман Вербицький: Заяву повернуто спеціалістові. (Перевірте кошторис.)",
                        "Тарас Ільницький: Висновок: погодити.",
                        "Роман Вербицький: Затверджено рішення.",
                        "система: Заявника повідомлено про рішення.");
        List<Instant> times = texts(history, "at").stream().map(Instant::parse).toList();
        assertThat(times).isSorted().allMatch(time -> !time.isAfter(clock.instant()));
        assertThat(LocalDate.parse(times.getFirst().toString().substring(0, 10)))
                .isBetween(filed.registeredOn().minusDays(1), filed.registeredOn());
    }

    /** Numbers and dates differ from run to run, so of each entry only the first sentence is compared. */
    private static String whoAndWhat(JsonNode event) {
        String text = event.path("text").asString().replaceAll(" Р-\\d{4}-\\d{6}: .*", ".");
        int first = text.startsWith("Висновок") ? text.indexOf('.') : text.indexOf(". ");
        String sentence = first < 0 ? text : text.substring(0, first + 1);
        String comment = event.path("comment").asString("");
        return event.path("actor").asString() + ": " + sentence + (comment.isEmpty() ? "" : " (" + comment + ")");
    }
}
