package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class ReviewIT extends FullService {
    @Test
    @DisplayName("AC-08.2 AC-06.3 The case has everything on one page, and the amount with all it was made of")
    void caseIsComplete() {
        JsonNode application = Samples.application(today());
        Filed filed = file(Samples.association(), application);
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);

        assertThat(file.path("data")).isEqualTo(application);
        assertThat(file.path("registry").path("found").asBoolean()).isTrue();
        assertThat(file.path("findings").isArray()).isTrue();
        // 185,000.00 + 3 × 100,000.15, of which 70 % are 339,500.315.
        assertThat(file.path("calculation")).isEqualTo(Client.JSON.readTree("""
                {"floors": 9, "floorsSource": "REGISTER", "price": "485000.45", "sharePercent": 70,
                 "cap": "600000.00", "amount": "339500.00"}"""));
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

    @Test
    @DisplayName("AC-08.3 A review says why: defects need a defect and a refusal needs a ground")
    void reviewNeedsItsReasons() {
        Filed filed = inReview();
        ObjectNode both = (ObjectNode) Samples.suspend("HEAD", "HEAD");
        both.set("refusalGround", Samples.refuse("FALSE_DATA").path("refusalGround"));

        assertThat(errors(filed, "{\"outcome\": \"SUSPEND\"}")).containsExactly("defects REQUIRED");
        assertThat(errors(filed, "{\"outcome\": \"SUSPEND\", \"defects\": []}")).containsExactly("defects REQUIRED");
        assertThat(errors(filed, "{\"outcome\": \"REFUSE\"}")).containsExactly("refusalGround REQUIRED");
        assertThat(errors(filed, both)).containsExactly("refusalGround NOT_ALLOWED", "defects[1].code NOT_ALLOWED");
        assertThat(errors(filed, ((ObjectNode) Samples.suspend("HEAD")).put("outcome", "APPROVE")))
                .containsExactly("defects NOT_ALLOWED");
        assertThat(status(filed)).isEqualTo("IN_REVIEW");
    }

    @Test
    @DisplayName("AC-08.5 Of two reviews at the same moment the first counts, the second is told so")
    void oneReviewCounts() throws Exception {
        Filed filed = inReview();
        CyclicBarrier together = new CyclicBarrier(2);
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            List<Future<Client.Answer>> answers = Stream.of("ilnytskyi", "kindrat")
                    .map(client::staff)
                    .map(token -> threads.submit(() -> {
                        together.await();
                        return client.post(filed.path() + "/reviews", token, Samples.APPROVE);
                    }))
                    .toList();
            List<Client.Answer> both =
                    new ArrayList<>(List.of(answers.get(0).get(), answers.get(1).get()));
            both.removeIf(answer -> answer.status() == 204);

            assertThat(both).hasSize(1);
            refused(both.getFirst(), 409, "WRONG_STATUS");
            assertThat(both.getFirst().json().path("detail").asString())
                    .isEqualTo("Зараз це неможливо. Стан заяви: На затвердженні.");
        }
        assertThat(caseFile(filed).path("reviews").size()).isEqualTo(1);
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

    @ParameterizedTest(
            name = "AC-18.4 What the specialist writes for the applicant goes by mail, so it has no links: {0}")
    @ValueSource(strings = {"https://osbb.example.com", "HTTP://OSBB.EXAMPLE.COM", "www.osbb.example.com"})
    void applicantsGetNoLinks(String link) {
        Filed filed = inReview();
        JsonNode suspend = Samples.suspend("CONTACT");
        ObjectNode defect = (ObjectNode) suspend.path("defects").path(0);
        for (String text : List.of("what", "requirement", "howToFix")) {
            defect.put(text, "Дивіться:\n" + link + ", там є все.");
        }
        JsonNode refuse = Samples.refuse("NOT_ACTIVE");
        ((ObjectNode) refuse.path("refusalGround")).put("text", "Дивіться:\n" + link + ", там є все.");

        assertThat(errors(filed, suspend))
                .containsExactly(
                        "defects[0].howToFix FORMAT", "defects[0].requirement FORMAT", "defects[0].what FORMAT");
        assertThat(errors(filed, refuse)).containsExactly("refusalGround.text FORMAT");
    }

    private List<String> errors(Filed filed, Object review) {
        Client.Answer answer = client.post(filed.path() + "/reviews", client.staff("ilnytskyi"), review.toString());
        refused(answer, 422, "VALIDATION_FAILED");
        return answer.json()
                .path("errors")
                .valueStream()
                .map(error -> error.path("field").asString() + " "
                        + error.path("code").asString())
                .toList();
    }
}
