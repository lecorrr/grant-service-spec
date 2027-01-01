package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.AMQP.BasicProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lab.testkit.BrokerUser;
import lab.testkit.LettersContract;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class LetterIT extends FullService {
    @Test
    @DisplayName("AC-18.3 The case says where each letter goes: to the address that the applicant had given by then")
    void everyMessageHasItsLetter() {
        Filed filed = movedToAnotherAddress();

        JsonNode messages = caseFile(filed).path("messages");

        assertThat(texts(messages, "text")).isEqualTo(texts(card(filed).path("messages"), "text"));
        List<JsonNode> letters =
                messages.valueStream().map(message -> message.path("letter")).toList();
        assertThat(letters)
                .extracting(letter -> letter.path("to").asString())
                .containsExactly("new@osbb.example.com", "head@osbb.example.com", "head@osbb.example.com");
        assertThat(letters)
                .extracting(letter -> letter.path("status").asString())
                .containsOnly("WAITING");
    }

    @Test
    @DisplayName("AC-18.1 Every message is asked to go by mail, too: in the same words, with the number in the subject")
    void lettersRepeatMessages() {
        Filed filed = movedToAnotherAddress();

        List<JsonNode> requests =
                requests(filed, 3).stream().map(BrokerUser.Received::event).toList();

        assertThat(requests)
                .allSatisfy(request -> assertThat(LettersContract.mistakesIn(request, "LetterRequested"))
                        .isEmpty())
                .extracting(request -> request.path("text").asString())
                .isEqualTo(texts(card(filed).path("messages"), "text").reversed());
        assertThat(requests)
                .extracting(request -> request.path("to").asString())
                .containsExactly("head@osbb.example.com", "head@osbb.example.com", "new@osbb.example.com");
        assertThat(requests)
                .extracting(request -> request.path("subject").asString())
                .containsExactly(
                        "Заява " + filed.number() + ": зареєстровано",
                        "Заява " + filed.number() + ": виправте недоліки",
                        "Заява " + filed.number() + ": видано рішення");
    }

    @Test
    void requestIsSignedAndKeptOnTheDisk() {
        BasicProperties request = requests(inReview(), 1).getFirst().properties();

        assertThat(request.getType()).isEqualTo("LetterRequested");
        assertThat(request.getUserId()).isEqualTo("grants");
        assertThat(request.getContentType()).isEqualTo("application/json");
        assertThat(request.getDeliveryMode()).isEqualTo(2);
    }

    @ParameterizedTest(name = "AC-18.3 The case says how the letter ended: {0}")
    @ValueSource(strings = {"letter-accepted", "letter-refused", "letter-given-up"})
    void caseSaysHowALetterEnded(String example) {
        Filed filed = inReview();
        ObjectNode news = LettersContract.example(example).put("letterId", letterId(filed));

        tell("LetterFinished", news);

        awaitLetter(filed, news.path("outcome").asString());
        assertThat(letterIn(filed).path("id")).isEqualTo(news.path("letterId"));
        assertThat(letterIn(filed).path("finishedAt")).isEqualTo(news.path("finishedAt"));
        assertThat(letterIn(filed).path("reason")).isEqualTo(news.path("reason"));
    }

    @Test
    void noLetterEndsInTheFuture() {
        Filed filed = inReview();
        Instant inAnHour = clock.instant().plus(Duration.ofHours(1));

        tell(
                "LetterFinished",
                LettersContract.example("letter-accepted")
                        .put("letterId", letterId(filed))
                        .put("finishedAt", inAnHour.toString()));

        awaitLetter(filed, "ACCEPTED");
        assertThat(Instant.parse(letterIn(filed).path("finishedAt").asString())).isBeforeOrEqualTo(clock.instant());
    }

    @Test
    void firstNewsStays() {
        Filed filed = inReview();
        Filed next = inReview();
        ObjectNode news = LettersContract.example("letter-accepted").put("letterId", letterId(filed));
        tell("LetterFinished", news);
        tell("LetterFinished", news.deepCopy().put("outcome", "REFUSED"));
        tell("LetterFinished", news.deepCopy().put("letterId", letterId(next)));

        awaitLetter(next, "ACCEPTED");
        assertThat(letterIn(filed).path("status").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("AC-18.2 AC-N07.1 Without the broker applications go on, and once it is back the letters leave")
    void lettersWaitForTheBroker() {
        BROKER.rabbitmqctl("stop_app");
        Filed filed;
        try {
            filed = awaitingDecision();
            decide(filed, Samples.CONFIRM);
            assertThat(caseFile(filed).path("messages")).hasSize(2);
            assertThat(letterIn(filed).path("status").asString()).isEqualTo("WAITING");
        } finally {
            BROKER.rabbitmqctl("start_app");
        }

        assertThat(requests(filed, 2)).hasSize(2);
    }

    @Test
    @DisplayName("AC-N07.1 A letter that the broker had no queue for is not taken for handed over")
    void lettersWaitForTheirQueue(CapturedOutput log) {
        BROKER.rabbitmqctl("delete_queue", "letters.requested");
        Filed filed = inReview();
        await().until(() -> log.getAll().contains("The broker does not take \"requested\": there is no queue for it"));

        BROKER.rabbitmqctl("import_definitions", "/tmp/definitions/2-letters.json");
        LETTERS.listen();

        assertThat(requests(filed, 1)).hasSize(1);
    }

    @Test
    @DisplayName("AC-N07.1 Without news for an hour a letter is handed over again, and its number stays the same")
    void letterIsHandedOverAgain() {
        Filed silent = inReview();
        Filed told = inReview();
        String id = letterId(silent);
        tell("LetterFinished", LettersContract.example("letter-accepted").put("letterId", letterId(told)));
        awaitLetter(told, "ACCEPTED");

        clock.forward(Duration.ofHours(1));

        assertThat(requests(silent, 2)).extracting(LetterIT::letterId).containsExactly(id, id);
        assertThat(requests(told, 1)).hasSize(1);
    }

    /** What the service leaves behind if it dies after the broker's receipt and before its own note. */
    @Test
    @DisplayName("AC-N07.1 A letter that the service had no time to note goes once more, with the same number")
    void letterWithoutANoteGoesAgain() throws SQLException {
        Filed filed = inReview();
        String id = letterId(filed);

        try (Connection superuser = superuser(database("grants"));
                Statement statement = superuser.createStatement()) {
            await().until(() -> statement.executeUpdate("update letters set handed_over_at = null where id = '" + id
                            + "' and handed_over_at is not null")
                    == 1);
        }

        assertThat(requests(filed, 2)).extracting(LetterIT::letterId).containsExactly(id, id);
    }

    @Test
    void newsThatCannotBeWrittenDownComesAgain(CapturedOutput log) throws SQLException {
        Filed filed = inReview();
        try (Connection superuser = superuser(database("grants"));
                Statement statement = superuser.createStatement()) {
            statement.execute("revoke update (finished_at) on letters from grants_app");
            try {
                tell(
                        "LetterFinished",
                        LettersContract.example("letter-accepted").put("letterId", letterId(filed)));
                await().until(() -> refusals(log) > 0);
            } finally {
                statement.execute("grant update (finished_at) on letters to grants_app");
            }
        }

        awaitLetter(filed, "ACCEPTED");
        assertThat(refusals(log)).as("tries, one a second").isLessThan(5);
    }

    private static long refusals(CapturedOutput log) {
        return log.getAll()
                .lines()
                .filter(line -> line.contains("An event was not taken"))
                .count();
    }

    @Test
    void newsWithoutSenseIsPutAside() {
        Filed filed = inReview();
        ObjectNode accepted = LettersContract.example("letter-accepted");
        int before = BROKER.messagesIn("letters.dead");

        // Nobody has asked for this letter.
        tell("LetterFinished", accepted);
        accepted.put("letterId", letterId(filed));
        tell("LetterFinished", LettersContract.example("letter-accepted").without("outcome"));
        tell("LetterFinished", accepted.deepCopy().put("outcome", "READ"));
        tell("LetterFinished", accepted.deepCopy().put("reason", "250 OK"));
        tell("LetterRead", accepted);
        LETTERS.send("finished.grants", properties("LetterFinished"), "Прийнято.");
        tell("LetterFinished", accepted.deepCopy().put("aFieldOfNextYear", "is no mistake"));

        awaitLetter(filed, "ACCEPTED");
        assertThat(BROKER.messagesIn("letters.dead")).isEqualTo(before + 6);
    }

    /** Three messages: registered, corrected with another address in it, approved. */
    private Filed movedToAnotherAddress() {
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        ObjectNode corrected = Samples.application(today());
        corrected.withObject("/contact").put("email", "new@osbb.example.com");
        accepted(client.post(filed.path() + "/corrections", filed.token(), corrected));
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.APPROVE);
        decide(filed, Samples.CONFIRM);
        return filed;
    }

    /** What the letters service was asked about an application, once there are so many. */
    private List<BrokerUser.Received> requests(Filed filed, int number) {
        await().until(() -> about(filed).size() >= number);
        return about(filed);
    }

    /** The numbers of applications would not do: a service with a database of its own begins them anew. */
    private List<BrokerUser.Received> about(Filed filed) {
        List<String> letters = caseFile(filed)
                .path("messages")
                .valueStream()
                .map(message -> message.path("letter").path("id").asString())
                .toList();
        return LETTERS.received().stream()
                .filter(request -> letters.contains(letterId(request)))
                .toList();
    }

    private String letterId(Filed filed) {
        return letterId(requests(filed, 1).getFirst());
    }

    private static String letterId(BrokerUser.Received request) {
        return request.event().path("letterId").asString();
    }

    private static void tell(String type, JsonNode news) {
        LETTERS.send("finished.grants", properties(type), news.toString());
    }

    private static BasicProperties properties(String type) {
        return new BasicProperties.Builder()
                .contentType("application/json")
                .type(type)
                .build();
    }

    private void awaitLetter(Filed filed, String status) {
        await().until(() -> letterIn(filed).path("status").asString(), status::equals);
    }

    /** With the latest message. */
    private JsonNode letterIn(Filed filed) {
        return caseFile(filed).path("messages").path(0).path("letter");
    }
}
