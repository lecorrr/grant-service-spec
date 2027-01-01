package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeadlinesTest {
    private static final Deadlines DEADLINES = new Deadlines(new WorkingCalendar(Set.of()));
    private static final LocalDate MONDAY = LocalDate.of(2027, 3, 1);
    private static final LocalDate THURSDAY = LocalDate.of(2027, 3, 4);

    @Test
    @DisplayName("AC-02.3 The decision is due on the thirtieth calendar day, or on the first working day after it")
    void decision() {
        assertThat(DEADLINES.decision(MONDAY, 0, false)).isEqualTo("2027-03-31");
        assertThat(DEADLINES.decision(THURSDAY, 0, false)).isEqualTo("2027-04-05");
    }

    @Test
    @DisplayName(
            "AC-09.3 The example of RULE-05: six days of waiting are added to the third of April, not to the fifth")
    void pause() {
        assertThat(DEADLINES.decision(THURSDAY, 6, false)).isEqualTo("2027-04-09");
    }

    @Test
    void anExtensionAddsToTheDaysOfAPause() {
        assertThat(DEADLINES.decision(MONDAY, 0, true)).isEqualTo("2027-04-15");
        assertThat(DEADLINES.decision(MONDAY, 6, true)).isEqualTo("2027-04-21");
    }

    @Test
    @DisplayName("AC-09.4 AC-25.2 Twenty calendar days to correct, and a Sunday is not the last of them")
    void correction() {
        assertThat(DEADLINES.correction(THURSDAY)).isEqualTo("2027-03-24");
        assertThat(DEADLINES.correction(MONDAY)).isEqualTo("2027-03-22");
    }

    @Test
    @DisplayName("AC-10.1 AC-25.1 Ten working days to explain")
    void explanation() {
        assertThat(DEADLINES.explanation(MONDAY)).isEqualTo("2027-03-15");
        assertThat(DEADLINES.explanation(THURSDAY)).isEqualTo("2027-03-18");
    }

    @Test
    @DisplayName("AC-09.7 Three working days to write about defects")
    void noticeOfDefects() {
        assertThat(DEADLINES.noticeOfDefects(MONDAY)).isEqualTo("2027-03-04");
        assertThat(DEADLINES.noticeOfDefects(THURSDAY)).isEqualTo("2027-03-09");
    }

    @Test
    @DisplayName("AC-10.4 An invitation extends the term while three working days are left")
    void invitation() {
        assertThat(DEADLINES.invitation(LocalDate.of(2027, 3, 31))).isEqualTo("2027-03-26");
        assertThat(DEADLINES.invitation(LocalDate.of(2027, 4, 1))).isEqualTo("2027-03-29");
    }

    @Test
    void reminder() {
        assertThat(DEADLINES.reminder(LocalDate.of(2027, 3, 31))).isEqualTo("2027-03-24");
    }

    @ParameterizedTest
    @DisplayName("AC-02.2 the day is the one in Kyiv")
    @CsvSource({
        "2026-03-02T21:59:59Z, 2026-03-02",
        "2026-03-02T22:00:00Z, 2026-03-03",
        "2026-07-01T20:59:59Z, 2026-07-01",
        "2026-07-01T21:00:00Z, 2026-07-02",
    })
    void dayInKyiv(Instant moment, LocalDate day) {
        assertThat(Kyiv.dayOf(moment)).isEqualTo(day);
    }

    @Test
    void aTermEndsAtMidnightInKyivAlsoOnTheDayTheClocksChange() {
        assertThat(Kyiv.endOf(LocalDate.of(2026, 3, 22))).isEqualTo("2026-03-22T22:00:00Z");
        assertThat(Kyiv.startOf(LocalDate.of(2026, 3, 29))).isEqualTo("2026-03-28T22:00:00Z");
        assertThat(Kyiv.endOf(LocalDate.of(2026, 3, 29))).isEqualTo("2026-03-29T21:00:00Z");
    }
}
