package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import tools.jackson.databind.JsonNode;

/** The agency's calendar, written down while the service runs. */
class WorkingDaysIT extends FullService {
    private static final String AS_THE_DUTY_PAGE_SAYS = DutyPage.example("Робочі й вихідні дні", "sql");

    /** What every start of the service does. {@link TermRecountIT} starts one. */
    @Autowired
    @Qualifier("termRecount") ApplicationRunner start;

    @AfterEach
    void weeksAreAsUsual() throws SQLException {
        asSuperuser("truncate calendar_exceptions");
    }

    @Test
    @DisplayName("AC-25.3 Days off and a working Saturday count from the moment when they are written down")
    void exceptionsCountAtOnce() throws SQLException {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        writeDown(monday.plusDays(7));
        writeDown(monday.plusDays(8));
        writeDown(monday.plusDays(12));

        review(filed, Samples.refuse("NOT_ACTIVE"));

        // Ten working days would end on the second Monday. Two are off now, and one Saturday is not.
        assertThat(card(filed).path("next").path("by").asString())
                .isEqualTo(monday.plusDays(15).toString());
    }

    @Test
    @DisplayName(
            "AC-25.4 A day off that was a mistake and is taken back makes no term shorter, and nobody gets a letter")
    void termNeverGetsShorter() throws Exception {
        LocalDate monday = nextMonday();
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        writeDown(monday.plusDays(21));
        start.run(new DefaultApplicationArguments());
        JsonNode longer = card(filed);
        assertThat(longer.path("next").path("by").asString())
                .isEqualTo(monday.plusDays(22).toString());

        asSuperuser("truncate calendar_exceptions");
        start.run(new DefaultApplicationArguments());

        assertThat(card(filed)).isEqualTo(longer);
    }

    @Test
    @DisplayName("AC-25.4 The duty page finds the cases that version 0.2 ended too early")
    void casesThatEndedTooEarly() throws SQLException {
        nextMonday();
        List<Filed> closed = List.of(inReview(), inReview());
        closed.forEach(filed -> review(filed, Samples.suspend("CONTACT")));
        List<Filed> refused = List.of(inReview(), inReview());
        refused.forEach(filed -> review(filed, Samples.refuse("NOT_ACTIVE")));
        forwardTo(today().plusDays(22));
        closed.forEach(filed -> awaitStatus(filed, "CLOSED"));
        refused.forEach(filed -> {
            awaitStatus(filed, "IN_REVIEW");
            review(filed, Samples.refuse("NOT_ACTIVE"));
            decide(filed, Samples.CONFIRM);
        });

        // What version 0.2 would have told the first of each: a Sunday, and ten days without regard to weekends.
        asSuperuser("""
                update suspensions set correct_by = suspended_on + 20
                where review_id in (select r.id from reviews r join applications a on a.id = r.application_id
                    where a.number = '%s')""".formatted(closed.getFirst().number()));
        asSuperuser("""
                update hearings set explain_by = explain_by - 4
                where review_id in (select r.id from reviews r join applications a on a.id = r.application_id
                    where a.number = '%s')""".formatted(refused.getFirst().number()));

        List<String> found = db.sql(
                        DutyPage.example("Після оновлення з версії 0.2", "sql").replace(";", ""))
                .query((row, index) -> row.getString("number") + " " + row.getString("status"))
                .list();
        assertThat(found)
                .contains(
                        closed.getFirst().number() + " CLOSED",
                        refused.getFirst().number() + " REFUSED")
                .doesNotContain(
                        closed.getLast().number() + " CLOSED", refused.getLast().number() + " REFUSED");
    }

    private static void writeDown(LocalDate day) throws SQLException {
        asSuperuser(AS_THE_DUTY_PAGE_SAYS.replace("2027-08-24", day.toString()));
    }
}
