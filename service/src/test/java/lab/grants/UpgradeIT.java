package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.net.http.HttpRequest.BodyPublishers;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Map;
import lab.registers.Building;
import lab.registers.Subject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Applications of version 0.1 that wait at every step of its process, and go on under this version. */
class UpgradeIT {
    private static final LocalDate LAST_DAY_OF_THE_OLD_VERSION = LocalDate.of(2027, 2, 28);

    private static OwnService service;

    @BeforeAll
    static void upgrade() throws SQLException {
        String database = FullService.databaseOfVersion01("of_version_0_1");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        service = OwnService.start(database, Map.of());
    }

    @AfterAll
    static void stop() {
        service.close();
    }

    /**
     * ЄДР was down. The old diagram goes on, so nobody asks about the building. It takes the latest decision tables, and
     * these count by the floors of the application when they are told of no others.
     */
    @Test
    void waitedForTheRegister() {
        FullService.REGISTERS
                .edr()
                .put(Subject.association("99000123", "ОСББ «СВІТАНОК»", "ЛИСЕНКО", "ТЕТЯНА ОЛЕКСІЇВНА"));
        Applicant svitanok = applicant("99000123");
        assertThat(svitanok.status()).isEqualTo("REGISTERED");

        accepted(service.client()
                .send(service.client().request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": 1}"))));

        svitanok.awaitStatus("IN_REVIEW");
        JsonNode file = svitanok.caseFile();
        assertThat(file.has("building")).isFalse();
        assertThat(file.path("calculation").path("floorsSource").asString()).isEqualTo("APPLICATION");
        assertThat(file.path("calculation").path("amount").asString()).isEqualTo("42000.00");
        approve(svitanok);
    }

    @Test
    void waitedForTheSpecialist() {
        approve(applicant("99000063"));
    }

    @Test
    void waitedForTheHeadOfTheDepartment() {
        Applicant dzherelo = applicant("99000092");
        assertThat(dzherelo.status()).isEqualTo("AWAITING_DECISION");

        decide(dzherelo);
    }

    @Test
    void waitedForTheCorrection() {
        FullService.REGISTERS
                .edr()
                .put(Subject.association(
                        "99000100", "ОСББ «ЯВІР»", Samples.HEAD_LAST_NAME, Samples.HEAD_FIRST_MIDDLE_NAME));
        Applicant yavir = applicant("99000100");
        assertThat(yavir.status()).isEqualTo("SUSPENDED");

        accepted(service.client()
                .post(yavir.path() + "/corrections", yavir.token(), Samples.application(LAST_DAY_OF_THE_OLD_VERSION)));

        yavir.awaitStatus("IN_REVIEW");
        approve(yavir);
    }

    @Test
    void waitedForTheExplanation() {
        Applicant obrii = applicant("99000117");
        assertThat(obrii.status()).isEqualTo("HEARING");

        accepted(service.client()
                .post(
                        obrii.path() + "/explanations",
                        obrii.token(),
                        Samples.explanation("Генератор живить лише насоси.")));

        obrii.awaitStatus("IN_REVIEW");
        assertThat(obrii.caseInVersion2().has("suspendBy")).isTrue();
        assertThat(obrii.caseInVersion2().has("inviteBy"))
                .as("its term was extended before")
                .isFalse();
        approve(obrii);
    }

    /** These were filed on the twenty-eighth of January, and version 0.1 had their term end on a Saturday. */
    @Test
    @DisplayName("AC-25.4 The terms that the old version had counted too short are longer, and their applicants know")
    void termsAreCountedAgain() {
        assertThat(applicant("99000063").messages())
                .filteredOn(text -> text.contains("ще раз порахували"))
                .singleElement()
                .asString()
                .endsWith("Рішення буде не пізніше 1 березня 2027.");
        assertThat(applicant("99000100").messages())
                .filteredOn(text -> text.contains("ще раз порахували"))
                .singleElement()
                .asString()
                .endsWith("Виправити заяву можна до 22 березня 2027 включно.");
        assertThat(applicant("99000117").messages())
                .filteredOn(text -> text.contains("ще раз порахували"))
                .singleElement()
                .asString()
                .endsWith("Надіслати пояснення можна до 12 березня 2027 включно.");
        assertThat(applicant("99000092").messages()).noneMatch(text -> text.contains("ще раз порахували"));
    }

    /** What was written before there were letters has none, and nobody gets them all at once. */
    @Test
    void decidedLongAgo() {
        Applicant sokil = applicant("99000028");

        JsonNode file = sokil.caseFile();

        assertThat(sokil.status()).isEqualTo("APPROVED");
        assertThat(file.path("messages")).hasSize(2).noneMatch(message -> message.has("letter"));
        assertThat(file.path("calculation").path("floorsSource").asString()).isEqualTo("APPLICATION");
    }

    /** The first application after the upgrade takes the new way, past the register of buildings. */
    @Test
    void newApplicationIsChecked() {
        Subject association = Samples.association();
        ObjectNode application = Samples.application(LAST_DAY_OF_THE_OLD_VERSION);
        Building building = Samples.building(application);
        FullService.REGISTERS.edr().put(association);
        FullService.REGISTERS.buildings().put(building);
        String token = service.client().association(association.code());

        accepted(service.client().submit(token, application));

        Applicant applicant = applicant(association.code());
        applicant.awaitStatus("IN_REVIEW");
        assertThat(applicant.caseFile().path("building").path("floors").asInt()).isEqualTo(9);
    }

    private static Applicant applicant(String associationCode) {
        return Applicant.of(service, associationCode);
    }

    private static void approve(Applicant applicant) {
        assertThat(applicant.status()).isEqualTo("IN_REVIEW");
        applicant.review(Samples.APPROVE);
        decide(applicant);
    }

    private static void decide(Applicant applicant) {
        applicant.decide(Samples.CONFIRM);
        assertThat(applicant.status()).isEqualTo("APPROVED");
        await().untilAsserted(() -> assertThat(applicant
                        .caseFile()
                        .path("messages")
                        .path(0)
                        .path("letter")
                        .path("status")
                        .asString())
                .isEqualTo("WAITING"));
    }

    private static void accepted(Client.Answer answer) {
        FullService.accepted(answer);
    }
}
