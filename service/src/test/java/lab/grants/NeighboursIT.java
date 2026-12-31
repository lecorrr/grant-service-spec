package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lab.registers.Mode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

/** What whoever is on duty finds at one address. The registers keep all tests of this suite, so each asks them anew. */
class NeighboursIT extends FullService {
    private static final Duration QUARTER = Duration.ofMinutes(15);

    @BeforeEach
    void everybodyAnswers() throws SQLException {
        inReview();
        endAllLetters();
        assertThat(statusOf("edr")).isEqualTo("UP");
        assertThat(statusOf("buildings")).isEqualTo("UP");
        assertThat(statusOf("letters")).isEqualTo("UP");
    }

    @Test
    @DisplayName("AC-N08.1 AC-N08.2 Since when ЄДР is silent, with a request and the error, until it answers again")
    void silentRegister() {
        Instant before = clock.instant();
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> questionsAbout(filed).size() == 1 && statusOf("edr").equals("DOWN"));

        JsonNode first = neighbour("edr");
        assertThat(moment(first, "silentSince")).isBetween(before.minusSeconds(1), clock.instant());
        assertThat(first.path("details").path("request").asString()).isEqualTo(lastUnanswered());
        assertThat(first.path("details").path("error").asString()).startsWith("fault Server.ServerProxy");

        clock.forward(QUARTER);
        await().until(() -> questionsAbout(filed).size() == 2);
        await().untilAsserted(() -> {
            JsonNode second = neighbour("edr");
            assertThat(moment(second, "silentSince")).isEqualTo(moment(first, "silentSince"));
            assertThat(second.path("details").path("request").asString())
                    .isEqualTo(lastUnanswered())
                    .isNotEqualTo(first.path("details").path("request").asString());
        });

        REGISTERS.edr().set(Mode.UP);
        clock.forward(QUARTER);
        awaitStatus(filed, "IN_REVIEW");
        assertThat(statusOf("edr")).isEqualTo("UP");
        assertThat(moment(neighbour("edr"), "lastAnswer")).isAfter(before.plus(QUARTER));
    }

    /** Which subject has the code it says, and what is known about the subject it does not. */
    @Test
    @DisplayName("AC-N08.1 A register that answers one question of two is as silent as before")
    void halfAnAnswer() throws SQLException {
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> statusOf("edr").equals("DOWN"));
        String since = neighbour("edr").path("details").path("silentSince").asString();
        clock.forward(QUARTER);
        await().until(() -> questionsAbout(filed).size() == 2);

        sql("""
                insert into registry_requests (id, check_id, operation, asked_at, finished_at)
                select uuidv7(), check_id, 'SearchSubjects', asked_at - interval '1 ms', asked_at
                from registry_requests where failure is not null order by asked_at desc limit 1""");

        assertThat(questionsAbout(filed)).hasSize(3);
        assertThat(neighbour("edr").path("details").path("silentSince").asString())
                .isEqualTo(since);
    }

    @Test
    @DisplayName(
            "AC-N08.1 AC-N08.2 The register of buildings is silent; after a day nobody asks it, and nobody can know")
    void registerThatNobodyAsks() {
        REGISTERS.buildings().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> statusOf("buildings").equals("DOWN"));

        JsonNode details = neighbour("buildings").path("details");
        assertThat(details.path("request").asString()).isEqualTo(lastUnansweredAboutBuildings());
        assertThat(details.path("error").asString()).isEqualTo("status 502");

        clock.forward(Duration.ofDays(1));
        awaitStatus(filed, "IN_REVIEW");
        clock.forward(Duration.ofMinutes(31));
        assertThat(neighbour("buildings")).isEqualTo(Client.JSON.readTree("{\"status\": \"UNKNOWN\"}"));
    }

    @Test
    @DisplayName("AC-N08.1 AC-N08.2 A letter without news for a quarter of an hour, and nobody has got one since")
    void noNewsOfALetter() throws SQLException {
        Filed filed = inReview();
        assertThat(statusOf("letters")).isEqualTo("UP");

        await().until(() -> handedOver(filed));
        clock.forward(QUARTER);

        JsonNode details = neighbour("letters").path("details");
        assertThat(statusOf("letters")).isEqualTo("DOWN");
        assertThat(details.path("request").asString()).isEqualTo(letterOf(filed));
        assertThat(moment(neighbour("letters"), "silentSince"))
                .isBetween(
                        clock.instant().minus(QUARTER).minusSeconds(20),
                        clock.instant().minus(QUARTER));
        assertThat(details.path("error").asString()).isEqualTo("no word of how it ended");
    }

    @Test
    @DisplayName("AC-N08.1 One letter that waits says nothing about the mail while others arrive, but not for ever")
    void letterThatWaitsAlone() throws SQLException {
        Filed waits = inReview();
        Filed arrives = inReview();
        clock.forward(QUARTER);
        endLetter(arrives);

        assertThat(statusOf("letters")).isEqualTo("UP");
        clock.forward(Duration.ofDays(4));
        endLetter(inReview());

        assertThat(statusOf("letters")).isEqualTo("DOWN");
        assertThat(neighbour("letters").path("details").path("request").asString())
                .isEqualTo(letterOf(waits));
    }

    @Test
    @DisplayName("AC-N08.2 A letter that the broker does not take is told from one that nobody has news of")
    void brokerIsAway() {
        BROKER.rabbitmqctl("stop_app");
        try {
            Filed filed = inReview();
            clock.forward(QUARTER);

            JsonNode details = neighbour("letters").path("details");
            assertThat(details.path("request").asString()).isEqualTo(letterOf(filed));
            assertThat(details.path("error").asString()).isEqualTo("the broker has not taken it");
            assertThat(readiness()).isEqualTo(200);
        } finally {
            BROKER.rabbitmqctl("start_app");
        }
    }

    @Test
    @DisplayName(
            "AC-N08.1 The address is open, says nothing about people, and a silent neighbour is not a broken service")
    void pageIsOpenAndReadinessIsOurOwn() {
        assertThat(page().status()).isEqualTo(200);
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> statusOf("edr").equals("DOWN"));

        Client.Answer page = page();

        assertThat(page.status()).isEqualTo(503);
        assertThat(page.json().path("components").propertyNames()).containsExactly("buildings", "edr", "letters");
        assertThat(page.response().body()).doesNotContain(filed.number(), "@", "+380");
        assertThat(readiness()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-N08.3 What the page for whoever is on duty shows is what the address says")
    void exampleOfTheDutyPage() {
        JsonNode example = Client.JSON.readTree(DutyPage.example("json"));
        REGISTERS.edr().set(Mode.FAULT);
        file(Samples.association(), Samples.application(today()));
        await().until(() -> statusOf("edr").equals("DOWN"));

        JsonNode real = page().json();

        assertThat(real.propertyNames()).containsAll(example.propertyNames());
        assertThat(details(real, "edr")).containsExactlyElementsOf(details(example, "edr"));
        assertThat(details(real, "buildings")).containsExactlyElementsOf(details(example, "buildings"));
    }

    @Test
    @DisplayName("AC-N08.3 The query of the duty page finds the applications whose letters were given up")
    void applicationsWithoutTheirLetters() throws SQLException {
        Filed lost = inReview();
        Filed arrived = inReview();
        endLetter(arrived);
        sql("update letters set outcome = 'GIVEN_UP', finished_at = now() where id = '" + letterOf(lost) + "'");

        List<String> numbers = db.sql(DutyPage.example("sql").replace(";", ""))
                .query(String.class)
                .list();

        assertThat(numbers).contains(lost.number()).doesNotContain(arrived.number());
    }

    private static Collection<String> details(JsonNode page, String neighbour) {
        return page.path("components").path(neighbour).path("details").propertyNames();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/edr", "/db", "/liveness", "/neighbours/edr"})
    void otherHealthIsClosed(String path) {
        assertThat(client.send(client.request("/actuator/health" + path).GET()).status())
                .isEqualTo(401);
    }

    private Client.Answer page() {
        return client.send(client.request("/actuator/health/neighbours").GET());
    }

    private int readiness() {
        return client.send(client.request("/actuator/health/readiness").GET()).status();
    }

    private JsonNode neighbour(String name) {
        return page().json().path("components").path(name);
    }

    private String statusOf(String name) {
        return neighbour(name).path("status").asString();
    }

    private static Instant moment(JsonNode neighbour, String detail) {
        return OffsetDateTime.parse(neighbour.path("details").path(detail).asString())
                .toInstant();
    }

    private String lastUnanswered() {
        return one("select id from registry_requests where failure is not null order by asked_at desc limit 1");
    }

    private String lastUnansweredAboutBuildings() {
        return one("select id from building_checks where failure is not null order by asked_at desc limit 1");
    }

    private String one(String sql) {
        return db.sql(sql).query(UUID.class).single().toString();
    }

    /** About its registration. */
    private String letterOf(Filed filed) {
        return db.sql("""
                        select l.id::text from letters l join applications a on a.id = l.application_id
                        where a.number = :number order by l.id limit 1""").param("number", filed.number()).query(String.class).single();
    }

    private boolean handedOver(Filed filed) {
        return db.sql("select handed_over_at is not null from letters where id = :id::uuid")
                .param("id", letterOf(filed))
                .query(Boolean.class)
                .single();
    }

    private void endLetter(Filed filed) throws SQLException {
        end("id = '" + letterOf(filed) + "'");
    }

    /** The other tests leave letters behind that will never have an end. */
    private void endAllLetters() throws SQLException {
        end("finished_at is null");
    }

    private void end(String which) throws SQLException {
        sql("update letters set outcome = 'ACCEPTED', finished_at = '" + clock.instant() + "' where " + which);
    }

    private static void sql(String change) throws SQLException {
        try (Connection superuser = superuser(database("grants"));
                Statement statement = superuser.createStatement()) {
            statement.execute(change);
        }
    }
}
