package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class MoneyTest {
    @Test
    void keepsEveryKopeck() {
        assertThat(Money.parse("485000.55")).isEqualTo(new Money(48_500_055)).hasToString("485000.55");
        assertThat(Money.parse("0.10").plus(Money.parse("0.20"))).hasToString("0.30");
        assertThat(Money.parse("185000.05").times(3)).hasToString("555000.15");
        assertThat(Money.ofHryvnias(339_500)).hasToString("339500.00");
        assertThat(Money.parse("0.00")).hasToString("0.00");
    }

    @ParameterizedTest
    @ValueSource(strings = {"185000", "185000.5", "185000.555", "-1.00", "1e2"})
    void takesNothingButHryvniasWithKopecks(String amount) {
        assertThatThrownBy(() -> Money.parse(amount)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refusesToOverflow() {
        assertThatThrownBy(() -> new Money(Long.MAX_VALUE).times(2)).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> new Money(Long.MAX_VALUE).plus(new Money(1))).isInstanceOf(ArithmeticException.class);
        assertThatThrownBy(() -> Money.ofHryvnias(Long.MAX_VALUE)).isInstanceOf(ArithmeticException.class);
    }
}
