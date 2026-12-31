package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CourierTest {
    @ParameterizedTest(name = "after {0} delays: {1}")
    @CsvSource({"0, PT1M", "1, PT2M", "2, PT4M", "4, PT16M", "5, PT30M", "300, PT30M"})
    void pausesGrowUpToHalfAnHour(int delays, Duration pause) {
        assertThat(Courier.pause(delays)).isEqualTo(pause);
    }
}
