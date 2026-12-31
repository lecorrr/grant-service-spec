package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Stream;
import lab.testkit.OwnProcess;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ConfigurableApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** The service as a process of its own, with its own settings, so that it can be killed. */
class CrashIT extends FullService {
    @Autowired
    ConfigurableApplicationContext serviceOfTheOtherTests;

    /** Not a job for BeforeEach: Spring starts it again before each test. */
    private void onlyTheProcessWorks() {
        serviceOfTheOtherTests.stop();
    }

    @AfterEach
    void mailServerBehaves() {
        MAIL.behaveAgain();
    }

    @Test
    @DisplayName(
            "AC-N07.1 AC-N07.2 Wherever the service dies the letter arrives, and twice only if the mail server had it")
    void letterOutlivesTheService() throws SQLException {
        onlyTheProcessWorks();
        ObjectNode request = request();
        ask(request);

        dieWithoutTheRight("insert");
        assertThat(letters(request))
                .as("taken from the broker, not written down")
                .isZero();

        MAIL.commands().clear();
        MAIL.answer("DATA", SmtpServer.SILENCE);
        runUntil(service -> MAIL.commands().contains("DATA"));
        MAIL.behaveAgain();
        assertThat(mails(request)).as("gone in the middle of the conversation").isEmpty();

        tenMinutesLater();
        dieWithoutTheRight("update (finished_at)");
        assertThat(mails(request)).as("accepted, and nobody has noted it").hasSize(1);

        tenMinutesLater();
        dieWithoutTheRight("update (reported_at)");
        assertThat(mails(request)).as("the only reason for a second letter").hasSize(2);
        assertThat(news(request)).as("told, and nobody has noted it").isNotEmpty();

        runUntil(service -> reported(request));
        assertThat(mails(request)).hasSize(2);
        assertThat(news(request).stream().map(news -> news.event()).distinct()).hasSize(1);
        assertThat(news(request).getFirst().event().path("outcome").asString()).isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("AC-N07.3 After a break letters leave no faster than one a second")
    void lettersLeaveOneByOne() {
        onlyTheProcessWorks();
        List<ObjectNode> requests =
                Stream.generate(FullService::request).limit(4).toList();
        requests.forEach(FullService::ask);

        runUntil(service -> requests.stream().noneMatch(request -> news(request).isEmpty()));

        List<Instant> arrivals = requests.stream()
                .map(request -> mails(request).getFirst().at())
                .sorted()
                .toList();
        for (int i = 1; i < arrivals.size(); i++) {
            assertThat(Duration.between(arrivals.get(i - 1), arrivals.get(i))).isGreaterThan(Duration.ofSeconds(1));
        }
    }

    @Test
    @DisplayName("AC-N07.2 A service that is asked to stop first hears what the mail server says")
    void stopWaitsForTheLetterUnderWay() {
        onlyTheProcessWorks();
        ObjectNode request = request();
        MAIL.answer(SmtpServer.END, SmtpServer.SILENCE);
        ask(request);

        try (OwnProcess service = start(Map.of())) {
            await().until(() -> mails(request).size() == 1);
            service.stop();
            await().until(() -> service.log().contains("Commencing graceful shutdown"));
            MAIL.behaveAgain();
            assertThat(service.exitValue()).as("SIGTERM").isEqualTo(143);
        }

        assertThat(db.sql("select outcome from letters where id = :id")
                        .param("id", id(request))
                        .query(String.class)
                        .single())
                .isEqualTo("ACCEPTED");
    }

    @Test
    @DisplayName("AC-N07.2 Two services at once share the letters, and each letter leaves once")
    void twoServicesShareTheLetters() {
        onlyTheProcessWorks();
        List<ObjectNode> requests =
                Stream.generate(FullService::request).limit(50).toList();
        Map<String, String> quick = Map.of("letters.pace", "20ms");
        MAIL.commands().clear();
        MAIL.answer("DATA", SmtpServer.SILENCE);

        try (OwnProcess first = start(quick);
                OwnProcess second = start(quick)) {
            await().atMost(Duration.ofSeconds(30))
                    .until(() -> Stream.of(first, second)
                            .allMatch(service -> service.log().contains("Started LettersApplication")));
            // One of them holds the only letter, and the other one looks for work fifty times a second.
            ask(requests.getFirst());
            await().during(Duration.ofMillis(300)).until(() -> lettersUnderWay() == 1);
            requests.stream().skip(1).forEach(FullService::ask);
            await().until(() -> lettersUnderWay() == 2);
            MAIL.behaveAgain();
            requests.forEach(FullService::awaitNews);

            assertThat(List.of(first, second))
                    .allSatisfy(service -> assertThat(service.log()).contains("ACCEPTED"));
        }
        assertThat(requests).allSatisfy(request -> assertThat(mails(request)).hasSize(1));
    }

    /** For as long as the mail server does not answer. */
    private static int lettersUnderWay() {
        return Collections.frequency(MAIL.commands(), "DATA");
    }

    private static OwnProcess start(Map<String, String> changes) {
        Map<String, String> settings = new HashMap<>(serviceSettings());
        settings.put("server.port", "0");
        settings.putAll(changes);
        return OwnProcess.start(LettersApplication.class, settings);
    }

    /** Then it is killed. */
    private static void runUntil(Predicate<OwnProcess> happened) {
        try (OwnProcess service = start(Map.of())) {
            await().atMost(Duration.ofSeconds(30)).until(() -> happened.test(service));
        }
    }

    /** It works until it has to write this down, and dies. */
    private static void dieWithoutTheRight(String right) throws SQLException {
        execute("revoke " + right + " on letters from letters_app");
        try {
            runUntil(service -> service.log().contains("permission denied for table letters"));
        } finally {
            execute("grant " + right + " on letters to letters_app");
        }
    }

    private static void tenMinutesLater() throws SQLException {
        execute("update letters set next_attempt_at = next_attempt_at - interval '10 minutes'");
    }

    private static void execute(String statement) throws SQLException {
        try (Connection superuser = databaseSuperuser();
                Statement connection = superuser.createStatement()) {
            connection.execute(statement);
        }
    }

    private boolean reported(JsonNode request) {
        return db.sql("select reported_at is not null from letters where id = :id")
                .param("id", id(request))
                .query(Boolean.class)
                .single();
    }
}
