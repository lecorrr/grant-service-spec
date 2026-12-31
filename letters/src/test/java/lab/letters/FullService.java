package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.AMQP.BasicProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import lab.testkit.Broker;
import lab.testkit.BrokerUser;
import lab.testkit.Database;
import lab.testkit.LettersContract;
import lab.testkit.OwnProcess;
import lab.testkit.Passwords;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.lifecycle.Startables;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * The whole service between a real broker, a real database and a mail server that does what it is told. All test classes
 * share them, so every test asks for letters of its own.
 */
@SpringBootTest(
        webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = {"letters.pace=20ms", "letters.poll=20ms"})
@Import(FullService.MovableTime.class)
abstract class FullService {
    static final Database POSTGRES = new Database();
    static final Broker BROKER = new Broker();
    static final SmtpServer MAIL = new SmtpServer();

    static {
        CompletableFuture<Void> broker = Startables.deepStart(BROKER);
        POSTGRES.start();
        Map<String, String> settings =
                Map.of("LETTERS_DB", database(), "LETTERS_DB_OWNER_PASSWORD", Passwords.of("letters_owner"));
        try (OwnProcess migration = OwnProcess.start(Migration.class, settings)) {
            assertThat(migration.exitValue()).as(migration::log).isZero();
        }
        broker.join();
    }

    /** The program that asks for letters. */
    static final BrokerUser GRANTS = new BrokerUser(BROKER, "grants", "letters.finished.grants");

    @Autowired
    TestClock clock;

    @Autowired
    JdbcClient db;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry settings) {
        serviceSettings().forEach((name, value) -> settings.add(name, () -> value));
    }

    static Map<String, String> serviceSettings() {
        return Map.of(
                "LETTERS_DB", database(),
                "LETTERS_DB_PASSWORD", Passwords.of("letters_app"),
                "BROKER", BROKER.address(),
                "LETTERS_BROKER_PASSWORD", Passwords.of("letters"),
                "MAIL_HOST", "localhost",
                "MAIL_PORT", String.valueOf(MAIL.port()),
                "MAIL_TLS", "false",
                "MAIL_SENDER", "no-reply@agency.example",
                "MAIL_SENDER_NAME", "Агенція");
    }

    /** After a test without a mail server the courier would keep quiet for a minute. */
    @BeforeEach
    void mailServerIsThere() {
        MAIL.behaveAgain();
        clock.forward(Duration.ofMinutes(1));
    }

    /** For whatever the service itself has no right to do. */
    static Connection databaseSuperuser() throws SQLException {
        return POSTGRES.superuser(database(), "public");
    }

    static String database() {
        return POSTGRES.address("letters");
    }

    /** The one of the contract, with a number of its own. */
    static ObjectNode request() {
        return LettersContract.example("letter-requested")
                .put("letterId", UUID.randomUUID().toString());
    }

    static void ask(JsonNode request) {
        GRANTS.send("requested", signed("LetterRequested"), request.toString());
    }

    static BasicProperties signed(String type) {
        return new BasicProperties.Builder()
                .contentType("application/json")
                .type(type)
                .userId("grants")
                .build();
    }

    static UUID id(JsonNode request) {
        return UUID.fromString(request.path("letterId").asString());
    }

    /** The copies of a letter that have come to the mail server. */
    static List<SmtpServer.Mail> mails(JsonNode request) {
        String messageId = "Message-ID: <" + id(request) + "@agency.example>";
        return MAIL.mails().stream()
                .filter(mail -> mail.content().contains(messageId))
                .toList();
    }

    /** What the program has heard about a letter. */
    static List<BrokerUser.Received> news(JsonNode request) {
        return GRANTS.received().stream()
                .filter(news -> news.event().path("letterId").equals(request.path("letterId")))
                .toList();
    }

    static JsonNode awaitNews(JsonNode request) {
        await().until(() -> !news(request).isEmpty());
        return news(request).getFirst().event();
    }

    void awaitReceived(JsonNode request) {
        await().until(() -> letters(request) == 1);
    }

    long letters(JsonNode request) {
        return db.sql("select count(*) from letters where id = :id")
                .param("id", id(request))
                .query(Long.class)
                .single();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class MovableTime {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }
}
