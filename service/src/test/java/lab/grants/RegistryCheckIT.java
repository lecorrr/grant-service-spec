package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;

class RegistryCheckIT extends FullService {

    @Test
    @DisplayName(
            "AC-03.1 AC-03.6 The case has what the register says, and when; nothing differs, so nothing is remarked")
    void answerIsInTheCase() {
        Instant before = clock.instant();
        Filed filed = inReview();

        JsonNode file = caseFile(filed);
        JsonNode registry = file.path("registry");

        assertThat(Instant.parse(registry.path("answeredAt").asString())).isBetween(before, clock.instant());
        assertThat(registry.path("found").asBoolean()).isTrue();
        assertThat(registry.path("name").asString()).startsWith("ОСББ «ДІМ ");
        assertThat(registry.path("state").asInt()).isEqualTo(1);
        assertThat(registry.path("stateText").asString()).isEqualTo("зареєстровано");
        assertThat(registry.path("legalFormCode").asString()).isEqualTo("855");
        assertThat(registry.path("heads").path(0).asString()).isEqualTo("ГНАТЮК ЛЕСЯ ОСТАПІВНА");
        assertThat(file.path("findings").isEmpty()).isTrue();
    }

    static Stream<Arguments> differences() {
        Subject good = Samples.association();
        return Stream.of(
                Arguments.of("AC-03.3 suspended", Samples.association().inState(-1, "призупинено"), "NOT_ACTIVE"),
                Arguments.of(
                        "AC-03.3 being closed", Samples.association().inState(2, "в стані припинення"), "NOT_ACTIVE"),
                Arguments.of("AC-03.3 closed", Samples.association().inState(3, "припинено"), "NOT_ACTIVE"),
                Arguments.of(
                        "AC-03.4 a company",
                        Samples.association().withForm("240", "ТОВАРИСТВО З ОБМЕЖЕНОЮ ВІДПОВІДАЛЬНІСТЮ"),
                        "OTHER_LEGAL_FORM"),
                Arguments.of(
                        "AC-03.5 another head",
                        Samples.association().withHeads(new Subject.Head(Subject.HEAD, "САВИЦЬКИЙ", "ЮРІЙ БОГДАНОВИЧ")),
                        "OTHER_HEAD"),
                Arguments.of(
                        "AC-04.3 the applicant may only sign",
                        Samples.association()
                                .withHeads(
                                        new Subject.Head(Subject.HEAD, "САВИЦЬКИЙ", "ЮРІЙ БОГДАНОВИЧ"),
                                        new Subject.Head(
                                                Subject.SIGNATORY,
                                                Samples.HEAD_LAST_NAME,
                                                Samples.HEAD_FIRST_MIDDLE_NAME)),
                        "OTHER_HEAD"),
                Arguments.of(
                        "AC-04.3 one of two heads",
                        Samples.association()
                                .withHeads(
                                        new Subject.Head(Subject.HEAD, "САВИЦЬКИЙ", "ЮРІЙ БОГДАНОВИЧ"),
                                        new Subject.Head(
                                                Subject.HEAD, Samples.HEAD_LAST_NAME, Samples.HEAD_FIRST_MIDDLE_NAME)),
                        ""),
                Arguments.of("AC-03.6 nothing differs", good, ""));
    }

    @ParameterizedTest(name = "{0}: {2}")
    @MethodSource("differences")
    void differenceIsRemarked(String name, Subject subject, String finding) {
        Filed filed = file(subject, Samples.application(today()));
        awaitStatus(filed, "IN_REVIEW");

        assertThat(texts(caseFile(filed).path("findings"), "code"))
                .isEqualTo(finding.isEmpty() ? List.of() : List.of(finding));
    }

    @Test
    @DisplayName("AC-03.2 AC-08.4 An unknown code is remarked, and a person decides what it means")
    void unknownCodeGoesToASpecialist() {
        String token = client.association("99000152");
        JsonNode application = Samples.application(today());
        REGISTERS.buildings().put(Samples.building(application));
        Client.Answer answer = client.submit(token, application);
        Filed filed = new Filed(token, answer.json());
        awaitStatus(filed, "IN_REVIEW");

        JsonNode file = caseFile(filed);

        assertThat(texts(file.path("findings"), "code")).containsExactly("NOT_FOUND");
        assertThat(file.path("registry").path("found").asBoolean(true)).isFalse();
        assertThat(file.has("decision")).isFalse();
    }

    @Test
    @DisplayName(
            "AC-05.1 AC-05.3 AC-05.2 A silent register keeps nobody from filing, and is asked again after 15 minutes")
    void silentRegisterIsAskedAgain() {
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        awaitUnavailableChecks(filed, 1);

        JsonNode next = card(filed).path("next");
        assertThat(next.path("actor").asString()).isEqualTo("REGISTRY");
        assertThat(next.path("text").asString())
                .isEqualTo("Чекаємо на відповідь державних реєстрів. Від вас нічого не потрібно.");

        clock.forward(Duration.ofMinutes(14));
        await().during(Duration.ofMillis(1500))
                .until(() -> questionsAbout(filed).size() == 1);
        clock.forward(Duration.ofMinutes(1));
        awaitUnavailableChecks(filed, 2);

        REGISTERS.edr().set(Mode.UP);
        clock.forward(Duration.ofMinutes(15));
        awaitStatus(filed, "IN_REVIEW");
        assertThat(texts(caseFile(filed).path("history"), "text"))
                .filteredOn(text -> text.startsWith("ЄДР"))
                .containsExactly(
                        "ЄДР не відповів. Запит повторюємо кожні 15 хвилин.", "ЄДР відповів, зауважень немає.");
    }

    @Test
    @DisplayName(
            "AC-16.1 A question is written down before it is asked: when, about which application, with which identifier")
    void questionIsWrittenDownFirst() {
        REGISTERS.edr().set(Mode.SILENT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().pollInterval(Duration.ofMillis(10))
                .until(() -> !questionsAbout(filed).isEmpty());

        assertThat(questionsAbout(filed)).containsExactly("SearchSubjects, not finished");
        awaitUnavailableChecks(filed, 1);
        assertThat(questionsAbout(filed)).containsExactly("SearchSubjects, no answer in time");

        REGISTERS.edr().set(Mode.UP);
        clock.forward(Duration.ofMinutes(15));
        awaitStatus(filed, "IN_REVIEW");
        assertThat(questionsAbout(filed))
                .containsExactly(
                        "SearchSubjects, no answer in time", "SearchSubjects, answered", "SubjectDetail, answered");
    }

    private void awaitUnavailableChecks(Filed filed, int number) {
        await().until(() ->
                db.sql("""
                                select count(*) from registry_checks c join applications a on a.id = c.application_id
                                where a.number = :number and c.outcome = 'UNAVAILABLE'""").param("number", filed.number()).query(Integer.class).single() == number);
    }
}
