package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** The agency's calendar, written down while the service runs. */
class WorkingDaysIT extends FullService {
    private static final String AS_THE_DUTY_PAGE_SAYS = DutyPage.example("Робочі й вихідні дні", "sql");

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

    private static void writeDown(LocalDate day) throws SQLException {
        asSuperuser(AS_THE_DUTY_PAGE_SAYS.replace("2027-08-24", day.toString()));
    }
}
