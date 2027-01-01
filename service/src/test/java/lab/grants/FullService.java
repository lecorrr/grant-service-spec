package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import lab.grants.rules.Kyiv;
import lab.grants.stand.StandClock;
import lab.registers.Building;
import lab.registers.Mode;
import lab.registers.Registers;
import lab.registers.Subject;
import lab.testkit.Broker;
import lab.testkit.BrokerUser;
import lab.testkit.Database;
import lab.testkit.OwnProcess;
import lab.testkit.Passwords;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.lifecycle.Startables;
import tools.jackson.databind.JsonNode;

/**
 * The whole service over HTTP, with a real PostgreSQL and a real RabbitMQ, prepared by the same scripts and the same
 * migration as the stand, and with the register simulator. All test classes share them. Time only goes forward here, so
 * every test makes its own associations and counts from its own first day.
 *
 * <p>A second engine needs an {@link OwnProcess}: they all have the same name, and the first that stops takes the name
 * away from the others, and Cockpit with it.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("stand")
abstract class FullService {
    static final String OBSERVER_PASSWORD = "Observer-password-1";
    private static final String EDR_TOKEN = "token of the register";

    private static final Database POSTGRES = new Database();
    static final Broker BROKER = new Broker();
    static final Registers REGISTERS =
            new Registers(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), EDR_TOKEN, List.of(), List.of());

    static {
        CompletableFuture<Void> broker = Startables.deepStart(BROKER);
        POSTGRES.start();
        migrate(database("grants"), OBSERVER_PASSWORD);
        broker.join();
    }

    /** What stands at the other end of the broker. There is only one: a second one would take half of the events. */
    static final BrokerUser LETTERS = new BrokerUser(BROKER, "letters", "letters.requested");

    @Autowired
    StandClock clock;

    @Autowired
    JdbcClient db;

    @LocalServerPort
    int port;

    Client client;

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry settings) {
        serviceSettings(database("grants")).forEach((name, value) -> settings.add(name, () -> value));
    }

    /** Short waits: the register answers at once, and the tests that silence it should not wait for long. */
    static Map<String, String> serviceSettings(String database) {
        return Map.ofEntries(
                Map.entry("GRANTS_DB", database),
                Map.entry("GRANTS_DB_PASSWORD", Passwords.of("grants_app")),
                Map.entry("EDR_URL", REGISTERS.address().toString()),
                Map.entry("EDR_TOKEN", EDR_TOKEN),
                Map.entry("grants.edr.answer-timeout", "500ms"),
                Map.entry("grants.edr.interval", "1ms"),
                Map.entry("grants.edr.poll", "100ms"),
                Map.entry(
                        "BUILDINGS_URL", REGISTERS.address().resolve("restapi").toString()),
                Map.entry("grants.buildings.answer-timeout", "500ms"),
                Map.entry("grants.buildings.interval", "1ms"),
                Map.entry("grants.buildings.poll", "100ms"),
                Map.entry("BROKER", BROKER.address()),
                Map.entry("GRANTS_BROKER_PASSWORD", Passwords.of("grants")),
                Map.entry("grants.letters.poll", "100ms"));
    }

    static void migrate(String database, String observerPassword) {
        migrate(database, observerPassword, Map.of());
    }

    static void migrate(String database, String observerPassword, Map<String, String> more) {
        Map<String, String> settings = new HashMap<>(more);
        settings.put("GRANTS_DB", database);
        settings.put("GRANTS_DB_OWNER_PASSWORD", Passwords.of("grants_owner"));
        settings.put("COCKPIT_PASSWORD", observerPassword);
        try (OwnProcess migration = OwnProcess.start(Migration.class, settings)) {
            assertThat(migration.exitValue()).as(migration::log).isZero();
        }
    }

    /** For whatever the service itself has no right to do. */
    static Connection superuser(String database) throws SQLException {
        return POSTGRES.superuser(database, "public,grants");
    }

    static void asSuperuser(String statement) throws SQLException {
        asSuperuser(database("grants"), statement);
    }

    static void asSuperuser(String database, String statement) throws SQLException {
        try (Connection superuser = superuser(database);
                Statement sql = superuser.createStatement()) {
            sql.execute(statement);
        }
    }

    /** Beside the database that all tests share, for a test that needs one to itself. */
    static String emptyDatabase(String name) throws SQLException {
        return POSTGRES.empty(name, "grants_owner");
    }

    /** As an older version left it, with somebody at every step of its process where an application can wait. */
    static String databaseOfVersion(String version) throws SQLException {
        return POSTGRES.restored(
                "of_version_" + version.replace('.', '_'), "grants_owner", "stand-%s.sql.gz".formatted(version));
    }

    static String database(String name) {
        return POSTGRES.address(name);
    }

    /** An application as its applicant knows it. */
    record Filed(String token, JsonNode receipt) {
        String path() {
            return "/api/v1/applications/" + text("id");
        }

        String pathInVersion2() {
            return "/api/v2/applications/" + text("id");
        }

        String number() {
            return text("number");
        }

        LocalDate registeredOn() {
            return LocalDate.parse(text("registeredOn"));
        }

        LocalDate decideBy() {
            return LocalDate.parse(text("decideBy"));
        }

        private String text(String field) {
            return receipt.path(field).asString();
        }
    }

    @BeforeEach
    void connect() {
        client = new Client(port);
    }

    LocalDate today() {
        return Kyiv.dayOf(clock.instant());
    }

    /** Where the days off are depends on the day of the week, so a test that counts a term begins it on a Monday. */
    LocalDate nextMonday() {
        forwardTo(today().with(TemporalAdjusters.next(DayOfWeek.MONDAY)));
        return today();
    }

    /** To the first moment of this day in Kyiv. */
    void forwardTo(LocalDate day) {
        clock.forward(Duration.between(clock.instant(), Kyiv.startOf(day)));
    }

    /** Both registers know what the application says about its building. */
    Filed file(Subject association, JsonNode application) {
        return file(association, application, Samples.building(application));
    }

    Filed file(Subject association, JsonNode application, Building building) {
        REGISTERS.edr().put(association);
        REGISTERS.buildings().put(building);
        String token = client.association(association.code());
        Client.Answer answer = client.submit(token, application);
        assertThat(answer.status()).as(answer.response().body()).isEqualTo(201);
        return new Filed(token, answer.json());
    }

    /** Filed, checked in the registers and waiting for a specialist. */
    Filed inReview() {
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitStatus(filed, "IN_REVIEW");
        return filed;
    }

    /** Reviewed by the specialist and waiting for the head of the department. */
    Filed awaitingDecision() {
        return awaitingDecision(Samples.application(today()));
    }

    Filed awaitingDecision(JsonNode application) {
        Filed filed = file(Samples.association(), application);
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.APPROVE);
        return filed;
    }

    JsonNode card(Filed filed) {
        Client.Answer answer = client.get(filed.path(), filed.token());
        assertThat(answer.status()).as(answer.response().body()).isEqualTo(200);
        return answer.json();
    }

    JsonNode caseFile(Filed filed) {
        Client.Answer answer = client.get(filed.path() + "/case", client.staff("ilnytskyi"));
        assertThat(answer.status()).as(answer.response().body()).isEqualTo(200);
        return answer.json();
    }

    String status(Filed filed) {
        return card(filed).path("status").asString();
    }

    void awaitStatus(Filed filed, String status) {
        await().pollInterval(Duration.ofMillis(50)).until(() -> status(filed), status::equals);
    }

    void review(Filed filed, Object review) {
        accepted(client.post(filed.path() + "/reviews", client.staff("ilnytskyi"), review.toString()));
    }

    void decide(Filed filed, Object decision) {
        accepted(client.post(filed.path() + "/decisions", client.staff("verbytskyi"), decision.toString()));
    }

    /** What the register was asked about this application and how it ended, in the order of asking. */
    List<String> questionsAbout(Filed filed) {
        return db.sql("""
                        select r.operation || ', ' || coalesce(r.failure,
                            case when r.finished_at is null then 'not finished' else 'answered' end)
                        from registry_requests r
                        join registry_checks c on c.id = r.check_id
                        join applications a on a.id = c.application_id
                        where a.number = :number
                        order by r.asked_at""").param("number", filed.number()).query(String.class).list();
    }

    /**
     * Until ЄДР was asked this often in vain and the process waits for its next turn. Whoever moves the clock earlier
     * moves it before the pause has begun, and then the pause ends later than the test expects.
     */
    void awaitPauseAfter(int questions, Filed filed) {
        await().until(() ->
                db.sql("""
                                select count(*) from registry_checks c join applications a on a.id = c.application_id
                                where a.number = :number and c.outcome = 'UNAVAILABLE'""").param("number", filed.number()).query(Integer.class).single() == questions);
    }

    static void accepted(Client.Answer answer) {
        assertThat(answer.status()).as(answer.response().body()).isBetween(200, 204);
    }

    static void refused(Client.Answer answer, int status, String code) {
        assertThat(answer.status()).as(answer.response().body()).isEqualTo(status);
        assertThat(answer.code()).isEqualTo(code);
        assertThat(answer.response().headers().firstValue("Content-Type")).contains("application/problem+json");
    }

    static List<String> texts(JsonNode list, String field) {
        return list.valueStream().map(item -> item.path(field).asString()).toList();
    }

    @AfterEach
    void repairTheRegisters() {
        REGISTERS.edr().set(Mode.UP);
        REGISTERS.buildings().set(Mode.UP);
    }
}
