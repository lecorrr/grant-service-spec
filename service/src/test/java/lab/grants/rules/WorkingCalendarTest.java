package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** 1 March 2027 is a Monday. */
class WorkingCalendarTest {
    private static final WorkingCalendar USUAL = new WorkingCalendar(Set.of());

    /** Monday the 8th is off, and Saturday the 13th is a working day instead of it. */
    private static final WorkingCalendar MOVED =
            new WorkingCalendar(Set.of(LocalDate.of(2027, 3, 8), LocalDate.of(2027, 3, 13)));

    @ParameterizedTest
    @DisplayName(
            "AC-25.3 People work from Monday to Friday, on public holidays too, unless somebody has said otherwise")
    @CsvSource({
        "2027-03-05, true, true",
        "2027-03-06, false, false",
        "2027-03-07, false, false",
        "2027-03-08, true, false",
        "2027-03-13, false, true",
        "2027-08-24, true, true",
    })
    void workingDays(LocalDate day, boolean usually, boolean thisTime) {
        assertThat(USUAL.isWorking(day)).isEqualTo(usually);
        assertThat(MOVED.isWorking(day)).isEqualTo(thisTime);
    }

    @ParameterizedTest
    @DisplayName("AC-25.2 A term whose last day is a day off ends on the first working day after it")
    @CsvSource({
        "2027-03-05, 2027-03-05, 2027-03-05",
        "2027-03-06, 2027-03-08, 2027-03-09",
        "2027-03-07, 2027-03-08, 2027-03-09",
        "2027-03-13, 2027-03-15, 2027-03-13",
    })
    void lastDay(LocalDate day, LocalDate usually, LocalDate thisTime) {
        assertThat(USUAL.notBefore(day)).isEqualTo(usually);
        assertThat(MOVED.notBefore(day)).isEqualTo(thisTime);
    }

    @ParameterizedTest
    @DisplayName("AC-25.1 Working days are counted from the day after the event, and days off are left out")
    @CsvSource({
        "2027-03-04,  1, 2027-03-05, 2027-03-05",
        "2027-03-04,  2, 2027-03-08, 2027-03-09",
        "2027-03-04, 10, 2027-03-18, 2027-03-18",
        "2027-03-06,  1, 2027-03-08, 2027-03-09",
    })
    void forward(LocalDate event, int days, LocalDate usually, LocalDate thisTime) {
        assertThat(USUAL.after(event, days)).isEqualTo(usually);
        assertThat(MOVED.after(event, days)).isEqualTo(thisTime);
    }

    @ParameterizedTest
    @CsvSource({
        "2027-03-09, 1, 2027-03-08, 2027-03-05",
        "2027-03-09, 2, 2027-03-05, 2027-03-04",
        "2027-03-15, 5, 2027-03-08, 2027-03-09",
    })
    void back(LocalDate end, int days, LocalDate usually, LocalDate thisTime) {
        assertThat(USUAL.before(end, days)).isEqualTo(usually);
        assertThat(MOVED.before(end, days)).isEqualTo(thisTime);
    }
}
