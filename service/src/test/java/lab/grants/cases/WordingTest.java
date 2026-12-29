package lab.grants.cases;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class WordingTest {
    @Test
    void daysAreWrittenAsInUkraine() {
        assertThat(Wording.day(LocalDate.of(2027, 1, 28))).isEqualTo("28 січня 2027");
        assertThat(Wording.day(LocalDate.of(2027, 8, 1))).isEqualTo("1 серпня 2027");
    }
}
