package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DeadlinesTest {
    private static final LocalDate MARCH_2 = LocalDate.of(2026, 3, 2);

    @Test
    @DisplayName("AC-02.3 the decision is due on the thirtieth calendar day after registration")
    void decision() {
        assertThat(Deadlines.decision(MARCH_2)).isEqualTo("2026-04-01");
    }

    @Test
    @DisplayName("AC-09.3 the example of RULE-05: six days of waiting move the decision by six days")
    void pause() {
        assertThat(Deadlines.afterPause(LocalDate.of(2026, 4, 1), LocalDate.of(2026, 3, 12), LocalDate.of(2026, 3, 18)))
                .isEqualTo("2026-04-07");
    }

    @Test
    void anApplicationCorrectedOnTheSameDayGainsNothing() {
        assertThat(Deadlines.afterPause(LocalDate.of(2026, 4, 1), MARCH_2, MARCH_2))
                .isEqualTo("2026-04-01");
    }

    @Test
    void theOtherTerms() {
        assertThat(Deadlines.afterHearing(LocalDate.of(2026, 4, 1))).isEqualTo("2026-04-16");
        assertThat(Deadlines.correction(MARCH_2)).isEqualTo("2026-03-22");
        assertThat(Deadlines.explanation(MARCH_2)).isEqualTo("2026-03-12");
        assertThat(Deadlines.reminder(LocalDate.of(2026, 4, 1))).isEqualTo("2026-03-27");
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
