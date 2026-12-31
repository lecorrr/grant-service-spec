package lab.letters;

import static lab.letters.SmtpServer.CONNECTION;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.AMQP.BasicProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lab.testkit.LettersContract;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.web.servlet.client.RestTestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class DeliveryIT extends FullService {
    private static final Duration MINUTE = Duration.ofMinutes(1);

    /** After a test without a mail server the courier would keep quiet for a minute. */
    @BeforeEach
    void mailServerIsThere() {
        MAIL.behaveAgain();
        clock.forward(MINUTE);
    }

    @Test
    @DisplayName("AC-18.1 AC-18.3 A letter arrives once, and its program hears when the mail server took it")
    void letterArrives() {
        ObjectNode request = request();
        Instant asked = clock.instant();

        ask(request);

        JsonNode news = awaitNews(request);
        assertThat(LettersContract.mistakesIn(news, "LetterFinished")).isEmpty();
        assertThat(news.path("outcome").asString()).isEqualTo("ACCEPTED");
        assertThat(Instant.parse(news.path("finishedAt").asString())).isBetween(asked, clock.instant());
        assertThat(mails(request)).hasSize(1);
        BasicProperties properties = news(request).getFirst().properties();
        assertThat(properties.getType()).isEqualTo("LetterFinished");
        assertThat(properties.getUserId()).isEqualTo("letters");
        assertThat(properties.getDeliveryMode()).as("kept on the disk").isEqualTo(2);
    }

    @Test
    @DisplayName(
            "AC-18.3 If the server refuses a letter for good, the program hears its words, and the next letter goes")
    void refusedLetterIsNotTriedAgain() {
        ObjectNode refused = request();
        ObjectNode next = request();
        MAIL.answer("RCPT", "550 5.1.1 No such mailbox");
        ask(refused);

        JsonNode news = awaitNews(refused);
        MAIL.behaveAgain();
        ask(next);

        assertThat(LettersContract.mistakesIn(news, "LetterFinished")).isEmpty();
        assertThat(news.path("outcome").asString()).isEqualTo("REFUSED");
        assertThat(news.path("reason").asString()).isEqualTo("550 5.1.1 No such mailbox");
        assertThat(awaitNews(next).path("outcome").asString()).isEqualTo("ACCEPTED");
        assertThat(mails(refused)).isEmpty();
    }

    @Test
    @DisplayName("AC-18.2 A letter that the server puts off goes again, and holds up no other")
    void letterThatIsPutOffGoesAgain() {
        ObjectNode greylisted = request();
        ObjectNode next = request();
        MAIL.answer("RCPT", "450 4.2.0 Greylisted");
        ask(greylisted);
        await().until(() -> delays(greylisted) == 1);
        MAIL.behaveAgain();

        ask(next);
        awaitNews(next);
        assertThat(mails(greylisted)).isEmpty();
        clock.forward(MINUTE);

        assertThat(awaitNews(greylisted).path("outcome").asString()).isEqualTo("ACCEPTED");
        assertThat(awaitNews(greylisted).has("reason")).isFalse();
    }

    @Test
    @DisplayName("AC-18.2 Without a mail server letters wait, and once it is back they leave")
    void lettersWaitForTheMailServer(CapturedOutput log) {
        List<ObjectNode> requests = List.of(request(), request(), request());
        MAIL.answer(CONNECTION, "421 4.3.2 Shutting down");
        requests.forEach(FullService::ask);
        requests.forEach(this::awaitReceived);

        // One letter a minute tries whether the server is back.
        await().until(() -> failedAttempts(requests) == 1);
        clock.forward(MINUTE);
        await().until(() -> failedAttempts(requests) == 2);
        MAIL.behaveAgain();
        clock.forward(MINUTE);

        assertThat(requests)
                .allSatisfy(
                        request -> assertThat(awaitNews(request).path("outcome").asString())
                                .isEqualTo("ACCEPTED"));
        assertThat(log.getAll().lines().filter(line -> line.contains("The mail server takes")))
                .satisfiesExactly(
                        away -> assertThat(away).contains("no letters: ").endsWith("421 4.3.2 Shutting down"),
                        back -> assertThat(back).endsWith("letters again"));
    }

    @Test
    @DisplayName("AC-18.3 A letter that is put off for three days is given up with the last words of the server")
    void letterIsGivenUpAfterThreeDays() {
        ObjectNode request = request();
        MAIL.answer("RCPT", "450 4.2.0 Greylisted");
        ask(request);
        await().until(() -> delays(request) == 1);

        MAIL.answer("RCPT", "452 4.2.2 Mailbox full");
        clock.forward(Duration.ofHours(71));
        await().until(() -> delays(request) == 2);
        assertThat(news(request)).isEmpty();
        clock.forward(Duration.ofHours(1));

        JsonNode news = awaitNews(request);
        assertThat(LettersContract.mistakesIn(news, "LetterFinished")).isEmpty();
        assertThat(news.path("outcome").asString()).isEqualTo("GIVEN_UP");
        assertThat(news.path("reason").asString()).isEqualTo("452 4.2.2 Mailbox full");
    }

    /** One a minute would take weeks for all that three days can bring. */
    @Test
    @DisplayName("AC-18.3 After three days without a mail server all letters are given up at once, tried or not")
    void lettersAreGivenUpTogether() {
        List<ObjectNode> requests = List.of(request(), request(), request());
        MAIL.answer(CONNECTION, "421 4.3.2 Shutting down");
        requests.forEach(FullService::ask);
        requests.forEach(this::awaitReceived);
        await().until(() -> failedAttempts(requests) == 1);

        clock.forward(Duration.ofDays(3));

        assertThat(requests).allSatisfy(request -> {
            assertThat(awaitNews(request).path("outcome").asString()).isEqualTo("GIVEN_UP");
            assertThat(awaitNews(request).path("reason").asString()).endsWith("421 4.3.2 Shutting down");
        });
    }

    @Test
    @DisplayName("AC-N07.1 Without the broker the mail goes on, and once it is back the program hears of it")
    void newsWaitsForTheBroker() {
        ObjectNode request = request();
        MAIL.answer("RCPT", "450 4.2.0 Greylisted");
        ask(request);
        await().until(() -> delays(request) == 1);

        BROKER.rabbitmqctl("stop_app");
        try {
            MAIL.behaveAgain();
            clock.forward(MINUTE);
            await().until(() -> mails(request).size() == 1);
        } finally {
            BROKER.rabbitmqctl("start_app");
        }

        assertThat(awaitNews(request).path("outcome").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("AC-N07.1 A program that has lost the news asks again and hears the same, and the letter stays one")
    void programMayAskAgain() {
        ObjectNode request = request();
        ask(request);
        awaitNews(request);

        ask(request);

        await().until(() -> news(request).size() == 2);
        assertThat(news(request).getLast().event())
                .isEqualTo(news(request).getFirst().event());
        assertThat(mails(request)).hasSize(1);
    }

    @Test
    void programWithoutAQueueHoldsNobodyUp() throws SQLException {
        try (Connection superuser = databaseSuperuser();
                Statement statement = superuser.createStatement()) {
            statement.execute("""
                    insert into letters (program, id, requested_at, received_at, recipient, subject, text, next_attempt_at)
                    values ('stranger', gen_random_uuid(), now(), now(), 'a@example.com', 'Тема', 'Текст', now())""");
        }
        ObjectNode request = request();

        ask(request);

        awaitNews(request);
        await().until(() -> db.sql("select reported_at is not null from letters where program = 'stranger'")
                .query(Boolean.class)
                .single());
    }

    @Test
    void logKnowsLettersOnlyByTheirNumbers(CapturedOutput log) {
        ObjectNode refused = request().put("to", "olena@example.com");
        ObjectNode late = request().put("to", "olena@example.com");
        MAIL.answer("RCPT", "550 5.1.1 <olena@example.com>: no such mailbox");
        ask(refused);
        awaitNews(refused);
        MAIL.answer("RCPT", "421 4.7.0 <olena@example.com>: too many letters");
        ask(late);
        await().until(() -> failedAttempts(List.of(late)) == 1);

        assertThat(log.getAll())
                .contains(id(refused) + ": REFUSED, 550 5.1.1")
                .contains("The mail server takes no letters: 421 4.7.0")
                .doesNotContain("olena", refused.path("subject").asString(), "too many letters");
    }

    @Test
    void onlyHealthIsServed(@LocalServerPort int port) {
        RestTestClient client = RestTestClient.bindToServer()
                .baseUrl("http://localhost:" + port)
                .build();

        client.get()
                .uri("/actuator/health/readiness")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .json("{\"status\": \"UP\"}");
        for (String path : List.of("/", "/actuator/env", "/actuator/metrics", "/letters")) {
            client.get().uri(path).exchange().expectStatus().isNotFound();
        }
    }

    private int delays(JsonNode request) {
        return db.sql("select coalesce(max(delays), 0) from letters where id = :id")
                .param("id", id(request))
                .query(Integer.class)
                .single();
    }

    private long failedAttempts(List<ObjectNode> requests) {
        return db.sql("select count(*) from letters where id in (:ids) and reason is not null")
                .param("ids", requests.stream().map(FullService::id).toList())
                .query(Long.class)
                .single();
    }
}
