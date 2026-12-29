package lab.grants.rules;

import java.io.Serializable;
import java.math.BigDecimal;

/** Hryvnias, counted in kopecks. */
public record Money(long kopecks) implements Serializable {
    private static final int KOPECKS_IN_HRYVNIA = 100;

    public Money {
        if (kopecks < 0) {
            throw new IllegalArgumentException("An amount below zero: " + kopecks);
        }
    }

    /** Takes what the contract allows, "185000.00", and nothing else. */
    public static Money parse(String amount) {
        BigDecimal hryvnias = new BigDecimal(amount);
        if (hryvnias.scale() != 2) {
            throw new IllegalArgumentException("Not hryvnias with kopecks: " + amount);
        }
        return new Money(hryvnias.unscaledValue().longValueExact());
    }

    public static Money ofHryvnias(long hryvnias) {
        return new Money(Math.multiplyExact(hryvnias, KOPECKS_IN_HRYVNIA));
    }

    public Money plus(Money other) {
        return new Money(Math.addExact(kopecks, other.kopecks));
    }

    public Money times(int quantity) {
        return new Money(Math.multiplyExact(kopecks, quantity));
    }

    /** As the API writes it: "339500.00". */
    @Override
    public String toString() {
        return BigDecimal.valueOf(kopecks, 2).toPlainString();
    }
}
