package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lab.grants.cases.AgencyDesk;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.BuildingFinding;
import lab.grants.cases.HistoryEvent;
import lab.grants.cases.NewApplication;
import lab.grants.cases.Submission;
import lab.grants.cases.Submission.EquipmentKind;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Money;
import lab.grants.rules.PersonName;
import lab.registers.Building;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What happens between the registers and the specialist to an application about several buildings. */
class SeveralBuildingsIT extends FullService {
    private static final String ADDRESS = "м. Київ, вул. Прикладна, ";

    @Autowired
    ApplicantDesk applicants;

    @Autowired
    AgencyDesk agency;

    @Test
    @DisplayName("AC-23.2 AC-23.3 Every building is asked about, compared and counted by itself")
    void everyBuildingByItself() {
        UUID id = file(building(1), building(2).withFloors(4), building(3).cancelled());

        AgencyDesk.CaseFile file = inReview(id);

        assertThat(file.buildings())
                .extracting(
                        report -> report.findings(),
                        report -> report.calculation().floors().number(),
                        report -> report.calculation().amount().toString())
                .containsExactly(
                        tuple(List.of(), 9, "339500.00"),
                        tuple(List.of(BuildingFinding.OTHER_FLOORS), 4, "242500.00"),
                        tuple(List.of(BuildingFinding.BUILDING_CANCELLED), 9, "339500.00"));
        assertThat(textsAbout(ADDRESS, file))
                .containsExactly(
                        ADDRESS + "1. Реєстр будівель відповів, зауважень немає.",
                        ADDRESS + "2. Реєстр будівель відповів. Поверхів у реєстрі будівель інша кількість.",
                        ADDRESS + "3. Реєстр будівель відповів. Ідентифікатор будинку анульовано.");
    }

    /** The register has an impossible number of floors for it, and such an answer is no answer. */
    @Test
    @DisplayName("AC-23.2 One building without an answer does not hold up the others, and a day is for all of them")
    void oneSilentBuilding() {
        UUID id = file(building(1).withFloors(0), building(2), building(3));
        await().until(() -> askedAbout(id), List.of("1 UNAVAILABLE")::equals);

        clock.forward(Duration.ofMinutes(15));

        List<String> others = List.of("1 UNAVAILABLE", "2 FOUND", "3 FOUND", "1 UNAVAILABLE");
        await().until(() -> askedAbout(id), others::equals);
        clock.forward(Duration.ofMinutes(23 * 60 + 45));
        AgencyDesk.CaseFile file = inReview(id);
        assertThat(file.buildings())
                .extracting(report -> report.findings())
                .containsExactly(List.of(BuildingFinding.FLOORS_NOT_CONFIRMED), List.of(), List.of());
        assertThat(file.buildings())
                .extracting(report -> report.calculation().floors().source().name())
                .containsExactly("APPLICATION", "REGISTER", "REGISTER");
        assertThat(textsAbout("Реєстр будівель не відповів", file)).hasSize(1);
        assertThat(textsAbout(ADDRESS, file))
                .first()
                .isEqualTo(
                        ADDRESS + "1. Реєстр будівель не відповідав добу. Поверхи не підтверджено реєстром будівель.");
    }

    @Test
    @DisplayName("AC-N06.3 Version 1 has such an application in its lists and shows no part of it")
    void version1LeadsToVersion2() {
        UUID id = file(building(1), building(2));
        String path = "/api/v1/applications/" + id;
        String applicant = client.association(inReview(id).application().associationCode());
        String specialist = client.staff("ilnytskyi");

        assertThat(texts(client.get("/api/v1/applications", applicant).json().path("items"), "id"))
                .containsExactly(id.toString());
        assertThat(List.of(
                        client.get(path, applicant),
                        client.post(path + "/corrections", applicant, Samples.application(today())),
                        client.post(path + "/explanations", applicant, Samples.explanation("Будинків справді два.")),
                        client.get(path + "/case", specialist),
                        client.post(path + "/reviews", specialist, Samples.APPROVE),
                        client.post(path + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM)))
                .allSatisfy(answer -> {
                    refused(answer, 409, "WRONG_STATUS");
                    assertThat(answer.json().path("detail").asString()).contains("кілька будинків");
                    assertThat(answer.response().headers().firstValue("Link"))
                            .get()
                            .asString()
                            .startsWith("</api/v2/applications/" + id);
                });
        refused(client.get(path, client.association(Samples.association().code())), 404, "APPLICATION_NOT_FOUND");
    }

    /** With nine floors. */
    private Building building(int number) {
        String identifier = Samples.building(Samples.application(today())).identifier();
        return Building.active(identifier, ADDRESS + number, 9);
    }

    /** The application says of every building that it has nine floors. */
    private UUID file(Building... buildings) {
        Stream.of(buildings).forEach(REGISTERS.buildings()::put);
        Subject association = Samples.association();
        REGISTERS.edr().put(association);
        var equipment = new Submission.Equipment(
                EquipmentKind.GENERATOR, "Дизельний генератор 12 кВт", 1, Money.parse("485000.45"));
        var submission = new Submission(
                new PersonName("Гнатюк", "Леся", "Остапівна"),
                new Submission.Contact("head@osbb.example.com", "+380671234567"),
                Stream.of(buildings)
                        .map(building -> new Submission.Building(
                                building.identifier(), building.address(), 9, 144, 4, List.of(equipment)))
                        .toList(),
                new Submission.Meeting("3/2026", today()));
        return applicants
                .submit(new NewApplication(association.code(), UUID.randomUUID().toString(), submission))
                .id();
    }

    private AgencyDesk.CaseFile inReview(UUID id) {
        return await().until(() -> agency.open(id), file -> file.application().status() == ApplicationStatus.IN_REVIEW);
    }

    /** The place of the building and how the question ended, in the order of asking. */
    private List<String> askedAbout(UUID id) {
        return db.sql("""
                        select building || ' ' || coalesce(outcome, 'not finished') from building_checks
                        where application_id = :id order by asked_at""").param("id", id).query(String.class).list();
    }

    private static List<String> textsAbout(String beginning, AgencyDesk.CaseFile file) {
        return file.history().stream()
                .map(HistoryEvent::what)
                .filter(text -> text.startsWith(beginning))
                .toList();
    }
}
