package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ReviewIT extends FullService {
    @Test
    @DisplayName("AC-08.2 AC-06.3 The case has everything on one page, and the amount with all it was made of")
    void caseIsComplete() {
        JsonNode file = caseFile(inReview());

        assertThat(file.path("data")).isEqualTo(Samples.application(today()));
        assertThat(file.path("registry").path("found").asBoolean()).isTrue();
        assertThat(file.path("findings").isArray()).isTrue();
        // 185,000.00 + 3 × 100,000.15, of which 70 % are 339,500.315.
        assertThat(file.path("calculation")).isEqualTo(Client.JSON.readTree("""
                {"price": "485000.45", "sharePercent": 70, "cap": "600000.00", "amount": "339500.00"}"""));
    }

    @Test
    @DisplayName("AC-08.1 A checked application is in the queue, and the nearest day of decision comes first")
    void queueIsOrderedByDeadline() {
        Filed first = inReview();
        forwardTo(today().plusDays(1));
        Filed second = inReview();
        forwardTo(today().plusDays(1));
        Filed third = inReview();

        List<String> numbers = queue("ilnytskyi", 100);

        assertThat(numbers).containsSubsequence(first.number(), second.number(), third.number());
        assertThat(queue("ilnytskyi", 1)).isEqualTo(numbers);
        assertThat(queue("verbytskyi", 100)).doesNotContain(first.number());
    }

    @Test
    void queueRefusesAMarkItDidNotGive() {
        String token = client.staff("ilnytskyi");

        refused(client.get("/api/v1/work-items?after=bm9ib2R5", token), 400, "MALFORMED_REQUEST");
        refused(client.get("/api/v1/work-items?after=***", token), 400, "MALFORMED_REQUEST");
        refused(client.get("/api/v1/work-items?limit=101", token), 400, "MALFORMED_REQUEST");
        refused(client.get("/api/v1/work-items?limit=many", token), 400, "MALFORMED_REQUEST");
    }

    /** All pages of a queue, one after the other. */
    private List<String> queue(String login, int limit) {
        String token = client.staff(login);
        List<String> numbers = new ArrayList<>();
        String next = "";
        do {
            JsonNode page = client.get("/api/v1/work-items?limit=" + limit + next, token)
                    .json();
            numbers.addAll(texts(page.path("items"), "number"));
            next = page.has("next") ? "&after=" + page.path("next").asString() : null;
        } while (next != null);
        return numbers;
    }
}
