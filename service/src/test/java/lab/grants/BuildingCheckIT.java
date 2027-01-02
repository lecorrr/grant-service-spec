package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.stream.Stream;
import lab.registers.Building;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.operaton.bpm.engine.ManagementService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class BuildingCheckIT extends FullService {
    private static final String SILENCE =
            "Реєстр будівель не відповів. Запит повторюємо кожні 15 хвилин, але не довше доби.";

    @Autowired
    ManagementService engine;

    @Test
    @DisplayName("AC-20.1 The building of the application and that of the register stand side by side, with the time")
    void answerIsInTheCase() {
        Instant before = clock.instant();
        ObjectNode application = Samples.application(today());
        String identifier = Samples.building(application).identifier();

        Filed filed = file(
                Samples.association(), application, Building.active(identifier, "м. Київ, просп. Прикладний, 12", 9));
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);
        assertThat(file.path("data").path("building").path("address").asString())
                .isEqualTo("м. Київ, вул. Прикладна, 12");
        assertThat(file.path("data").path("building").path("floors").asInt()).isEqualTo(9);
        JsonNode answer = file.path("building");
        assertThat(Instant.parse(answer.path("answeredAt").asString())).isBetween(before, clock.instant());
        assertThat(answer.path("found").asBoolean()).isTrue();
        assertThat(answer.path("status").asString()).isEqualTo("ACTIVE");
        assertThat(answer.path("address").asString()).isEqualTo("м. Київ, просп. Прикладний, 12");
        assertThat(answer.path("floors").asInt()).isEqualTo(9);
    }

    static Stream<Arguments> differences() {
        return Stream.of(
                Arguments.of("AC-20.2 other floors", active(5), "OTHER_FLOORS"),
                Arguments.of("AC-20.3 floors unknown", active(9).withoutFloors(), "FLOORS_NOT_CONFIRMED"),
                Arguments.of("AC-20.4 cancelled", active(9).cancelled(), "BUILDING_CANCELLED"),
                Arguments.of("nothing differs", active(9), ""));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("differences")
    void differenceIsRemarked(String name, Building building, String finding) {
        ObjectNode application = Samples.application(today());
        application.withObject("/building").put("identifier", building.identifier());

        Filed filed = file(Samples.association(), application, building);
        awaitStatus(filed, "IN_REVIEW");

        assertThat(texts(caseFile(filed).path("findings"), "code"))
                .isEqualTo(finding.isEmpty() ? List.of() : List.of(finding));
    }

    @Test
    @DisplayName("AC-20.4 An identifier that the register does not know is remarked")
    void unknownIdentifierIsRemarked() {
        Subject association = Samples.association();
        REGISTERS.edr().put(association);
        String token = client.association(association.code());
        Filed filed = new Filed(
                token, client.submit(token, Samples.application(today())).json());
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);

        assertThat(texts(file.path("findings"), "code")).containsExactly("BUILDING_NOT_FOUND");
        assertThat(file.path("building").path("found").asBoolean(true)).isFalse();
    }

    @Test
    @DisplayName("AC-20.3 Without an identifier nobody is asked, and the floors are not confirmed")
    void applicationWithoutIdentifier() {
        ObjectNode application = Samples.application(today());
        Building building = Samples.building(application);
        application.withObject("/building").remove("identifier");

        Filed filed = file(Samples.association(), application, building);
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);
        assertThat(texts(file.path("findings"), "code")).containsExactly("FLOORS_NOT_CONFIRMED");
        assertThat(file.has("building")).isFalse();
        assertThat(checksOf(filed)).isEmpty();
        assertThat(texts(file.path("history"), "text").getLast())
                .isEqualTo("Ідентифікатора будинку в заяві немає. Поверхи не підтверджено реєстром будівель.");
    }

    @Test
    @DisplayName("AC-21.1 A silent register is asked every 15 minutes, and after a day the case goes on without it")
    void silentRegisterIsAskedForADay() {
        REGISTERS.buildings().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitFailures(filed, 1);

        clock.forward(Duration.ofMinutes(14));
        await().during(Duration.ofMillis(1500)).until(() -> checksOf(filed).size() == 1);
        clock.forward(Duration.ofMinutes(1));
        awaitFailures(filed, 2);
        assertThat(status(filed)).isEqualTo("REGISTERED");
        clock.forward(Duration.ofMinutes(23 * 60 + 45));

        awaitStatus(filed, "IN_REVIEW");
        JsonNode file = caseFile(filed);
        assertThat(texts(file.path("findings"), "code")).containsExactly("FLOORS_NOT_CONFIRMED");
        assertThat(file.has("building")).isFalse();
        assertThat(texts(file.path("history"), "text"))
                .filteredOn(text -> text.startsWith("Реєстр будівель"))
                .containsExactly(
                        SILENCE, "Реєстр будівель не відповідав добу. Поверхи не підтверджено реєстром будівель.");
    }

    @ParameterizedTest(name = "AC-21.2 {0} does not mean that the building does not exist")
    @EnumSource(
            value = Mode.class,
            names = {"SILENT", "GARBAGE", "FOREIGN"})
    void brokenAnswerIsNoAnswer(Mode mode) {
        REGISTERS.buildings().set(mode);
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitFailures(filed, 1);
        assertThat(caseFile(filed).path("findings").isEmpty()).isTrue();

        REGISTERS.buildings().set(Mode.UP);
        clock.forward(Duration.ofMinutes(15));

        awaitStatus(filed, "IN_REVIEW");
        assertThat(caseFile(filed).path("findings").isEmpty()).isTrue();
        assertThat(checksOf(filed)).hasSize(2).last().isEqualTo("FOUND");
    }

    /** Both write about the same application. The answer has to give way, and that is neither a deadlock nor a failure. */
    @Test
    void dayEndsWhileTheAnswerIsWrittenDown(CapturedOutput log) throws SQLException {
        Filed filed;
        try (Barrier whileTheAnswerIsWrittenDown = Barrier.at("calculations")) {
            filed = file(Samples.association(), Samples.application(today()));
            whileTheAnswerIsWrittenDown.awaitWaiting(1);
            engine.setJobDuedate(endOfTheDay(filed), Date.from(clock.instant()));
            whileTheAnswerIsWrittenDown.awaitWaiting(2);
        }

        awaitStatus(filed, "IN_REVIEW");
        assertThat(checksOf(filed)).containsExactly("not finished");
        assertThat(texts(caseFile(filed).path("findings"), "code")).containsExactly("FLOORS_NOT_CONFIRMED");
        assertThat(log).doesNotContain("deadlock").doesNotContain("attempts left");
    }

    /** The timer of the day is started by hand, so that it surely comes while the question is on its way. */
    @Test
    void dayEndsWhileTheQuestionIsOnItsWay(CapturedOutput log) {
        REGISTERS.buildings().set(Mode.SILENT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().pollInterval(Duration.ofMillis(10)).until(() -> !checksOf(filed).isEmpty());

        engine.executeJob(endOfTheDay(filed));

        awaitStatus(filed, "IN_REVIEW");
        await().until(() -> log.getAll()
                .contains("The answer for the step building-check of " + filed.number() + " came too late"));
        assertThat(checksOf(filed)).containsExactly("not finished");
        REGISTERS.buildings().set(Mode.UP);
        assertThat(caseFile(inReview()).path("findings").isEmpty()).isTrue();
    }

    @Test
    void correctedBuildingIsAskedAboutAnew() {
        ObjectNode application = Samples.application(today());
        Filed filed = file(
                Samples.association(),
                application,
                Samples.building(application).cancelled());
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.suspend("BUILDING"));
        REGISTERS.buildings().set(Mode.FAULT);
        ObjectNode corrected = Samples.application(today());
        REGISTERS.buildings().put(Samples.building(corrected));

        accepted(client.post(filed.path() + "/corrections", filed.token(), corrected));
        awaitFailures(filed, 1);
        assertThat(caseFile(filed).has("building")).isFalse();
        REGISTERS.buildings().set(Mode.UP);
        clock.forward(Duration.ofMinutes(15));
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);
        assertThat(file.path("building").path("status").asString()).isEqualTo("ACTIVE");
        assertThat(file.path("findings").isEmpty()).isTrue();
    }

    /** How every question about the building ended, in the order of asking. */
    private List<String> checksOf(Filed filed) {
        return db.sql("""
                        select coalesce(c.outcome, 'not finished') from building_checks c
                        join applications a on a.id = c.application_id
                        where a.number = :number order by c.asked_at""").param("number", filed.number()).query(String.class).list();
    }

    private void awaitFailures(Filed filed, int number) {
        await().until(() ->
                checksOf(filed).stream().filter("UNAVAILABLE"::equals).count() == number);
    }

    private String endOfTheDay(Filed filed) {
        return engine.createJobQuery()
                .activityId("building-check-day-over")
                .processInstanceId(processOf(filed))
                .singleResult()
                .getId();
    }

    private String processOf(Filed filed) {
        return db.sql("select proc_inst_id_ from act_ru_execution where business_key_ = :number")
                .param("number", filed.number())
                .query(String.class)
                .single();
    }

    private static Building active(int floors) {
        return Samples.building(Samples.application(LocalDate.EPOCH)).withFloors(floors);
    }
}
