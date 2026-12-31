package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lab.grants.rules.Kyiv;
import lab.grants.stand.StandClock;
import lab.registers.Building;
import lab.registers.Mode;
import lab.registers.Registers;
import lab.registers.Subject;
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
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;
import tools.jackson.databind.JsonNode;

/**
 * The whole service over HTTP, with a real PostgreSQL that was prepared by the same script and the same migration as the
 * stand, and with the register simulator. All test classes share them. Time only goes forward here, so every test makes
 * its own associations and counts from its own first day.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@ActiveProfiles("stand")
abstract class FullService {
    static final String OBSERVER_PASSWORD = "Observer-password-1";
    private static final String EDR_TOKEN = "token of the register";
    private static final String OWNER_PASSWORD = "owner's";
    private static final String APP_PASSWORD = "app's";

    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(System.getProperty("postgres.image"))
            .withEnv(Map.of("GRANTS_DB_OWNER_PASSWORD", OWNER_PASSWORD, "GRANTS_DB_PASSWORD", APP_PASSWORD))
            .withCopyFileToContainer(
                    MountableFile.forHostPath("../deploy/postgres/roles.sh"), "/docker-entrypoint-initdb.d/roles.sh");
    static final Registers REGISTERS =
            new Registers(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), EDR_TOKEN, List.of(), List.of());

    static {
        POSTGRES.start();
        migrate(database("grants"), OBSERVER_PASSWORD);
    }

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
                Map.entry("GRANTS_DB_PASSWORD", APP_PASSWORD),
                Map.entry("EDR_URL", REGISTERS.address().toString()),
                Map.entry("EDR_TOKEN", EDR_TOKEN),
                Map.entry("grants.edr.answer-timeout", "500ms"),
                Map.entry("grants.edr.interval", "1ms"),
                Map.entry("grants.edr.poll", "100ms"),
                Map.entry(
                        "BUILDINGS_URL", REGISTERS.address().resolve("restapi").toString()),
                Map.entry("grants.buildings.answer-timeout", "500ms"),
                Map.entry("grants.buildings.interval", "1ms"),
                Map.entry("grants.buildings.poll", "100ms"));
    }

    static void migrate(String database, String observerPassword) {
        migrate(database, observerPassword, Map.of());
    }

    static void migrate(String database, String observerPassword, Map<String, String> more) {
        Map<String, String> settings = new HashMap<>(more);
        settings.put("GRANTS_DB", database);
        settings.put("GRANTS_DB_OWNER_PASSWORD", OWNER_PASSWORD);
        settings.put("COCKPIT_PASSWORD", observerPassword);
        try (OwnProcess migration = OwnProcess.start(Migration.class, settings)) {
            assertThat(migration.exitValue()).as(migration::log).isZero();
        }
    }

    /** For whatever the service itself has no right to do. */
    static Connection superuser(String database) throws SQLException {
        return DriverManager.getConnection(
                "jdbc:postgresql://" + database + "?currentSchema=public,grants",
                POSTGRES.getUsername(),
                POSTGRES.getPassword());
    }

    /** Beside the database that all tests share, for a test that needs one to itself. */
    static String emptyDatabase(String name) throws SQLException {
        try (Connection superuser = superuser(database("postgres"));
                Statement statement = superuser.createStatement()) {
            statement.execute("create database " + name + " owner grants_owner");
        }
        return database(name);
    }

    static String database(String name) {
        return POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432) + "/" + name;
    }

    /** An application as its applicant knows it. */
    record Filed(String token, JsonNode receipt) {
        String path() {
            return "/api/v1/applications/" + text("id");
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
