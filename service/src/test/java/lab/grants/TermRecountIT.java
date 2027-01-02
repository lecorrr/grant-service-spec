package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest.BodyPublishers;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lab.grants.rules.Kyiv;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Days off that are announced while the terms are running. The stand begins on Monday, the first of February 2027. */
class TermRecountIT {
    private static final String DAY_OFF = DutyPage.example("Робочі й вихідні дні", "sql");

    @Test
    @DisplayName(
            "AC-25.4 A start makes the terms longer, tells the applicants once, and then nothing ends by the old day")
    void everyStartCountsTheTermsAgain() throws SQLException {
        String database = FullService.emptyDatabase("recount");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD);
        Subject heard = Samples.association();
        Subject suspended = Samples.association();
        Subject waiting = Samples.association();
        try (OwnService service = OwnService.start(database, Map.of())) {
            file(service, heard).review(Samples.refuse("NOT_ACTIVE"));
            file(service, suspended).review(Samples.suspend("CONTACT"));
            file(service, waiting);
            assertThat(respondBy(service, heard)).isEqualTo("2027-02-15");
            assertThat(respondBy(service, suspended)).isEqualTo("2027-02-22");
            assertThat(decideBy(service, waiting)).isEqualTo("2027-03-03");
        }

        for (String day : new String[] {"2027-02-15", "2027-02-22", "2027-03-03"}) {
            FullService.asSuperuser(database, DAY_OFF.replace("2027-08-24", day));
        }
        // Somebody starts it again when the old day of the first one is over: the clock goes on from the last event.
        FullService.asSuperuser(database, """
                insert into history (application_id, happened_at, actor, what)
                select id, '2027-02-16 10:00 Europe/Kyiv', 'система', 'Сервіс не працював.' from applications limit 1""");

        // It comes first and has lost its process.
        FullService.asSuperuser(database, """
                insert into applications (id, number, association_code, submission_key, status, registered_on, decide_by)
                values ('00000000-0000-7000-8000-000000000001', 'ДЗ-2027-999999', '99999999', 'broken', 'IN_REVIEW',
                    '2027-02-01', '2027-02-02')""");

        try (OwnService service = OwnService.start(database, Map.of())) {
            assertThat(service.process().log())
                    .containsSubsequence(
                            "applications have moved to the newest model",
                            "The terms of application 00000000-0000-7000-8000-000000000001 are not counted again",
                            "ДЗ-2027-999999 has no process",
                            "The terms of 3 applications have become longer",
                            "starting to acquire jobs");
            assertThat(respondBy(service, heard)).isEqualTo("2027-02-16");
            assertThat(respondBy(service, suspended)).isEqualTo("2027-02-23");
            assertThat(decideBy(service, waiting)).isEqualTo("2027-03-04");
            assertThat(endsInCockpit(database)).contains(Kyiv.endOf(LocalDate.of(2027, 3, 4)));
            assertThat(Applicant.of(service, heard.code()).messages().getFirst())
                    .endsWith("Надіслати пояснення можна до 16 лютого 2027 включно.");
            assertThat(Applicant.of(service, suspended.code()).messages().getFirst())
                    .endsWith("Виправити заяву можна до 23 лютого 2027 включно.");
            assertThat(Applicant.of(service, waiting.code()).messages().getFirst())
                    .endsWith("Рішення буде не пізніше 4 березня 2027.");

            assertThat(Applicant.of(service, heard.code()).status()).isEqualTo("HEARING");
            pass(service, 1);
            Applicant.of(service, heard.code()).awaitStatus("IN_REVIEW");
            pass(service, 6);
            assertThat(Applicant.of(service, suspended.code()).status()).isEqualTo("SUSPENDED");
        }
    }

    private static Applicant file(OwnService service, Subject association) {
        JsonNode application = Samples.application(LocalDate.of(2027, 2, 1));
        FullService.REGISTERS.edr().put(association);
        FullService.REGISTERS.buildings().put(Samples.building(application));
        FullService.accepted(service.client().submit(service.client().association(association.code()), application));
        Applicant applicant = Applicant.of(service, association.code());
        applicant.awaitStatus("IN_REVIEW");
        return applicant;
    }

    private static String respondBy(OwnService service, Subject association) {
        return Applicant.of(service, association.code())
                .card()
                .path("next")
                .path("by")
                .asString();
    }

    private static String decideBy(OwnService service, Subject association) {
        return Applicant.of(service, association.code()).card().path("decideBy").asString();
    }

    /** The term of every task, as the engine shows it. */
    private static List<Instant> endsInCockpit(String database) throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery("select due_date_ from act_ru_task")) {
            List<Instant> ends = new ArrayList<>();
            while (rows.next()) {
                ends.add(rows.getTimestamp(1).toInstant());
            }
            return ends;
        }
    }

    private static void pass(OwnService service, int days) {
        FullService.accepted(service.client()
                .send(service.client()
                        .request("/stand/clock")
                        .POST(BodyPublishers.ofString("{\"days\": " + days + "}"))));
    }
}
