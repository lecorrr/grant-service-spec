package lab.grants.cases;

import java.time.LocalDate;
import lab.grants.rules.Money;

/**
 * How much the programme pays, and why this much. The rules are in grant-amount.dmn. An edition of them is named by its
 * first day.
 */
public record Calculation(Floors floors, LocalDate edition, Money price, int sharePercent, Money cap, Money amount) {
    /** The register's floors count, and those of the application where the register names none. */
    public record Floors(int number, Source source) {}

    public enum Source {
        REGISTER,
        APPLICATION
    }
}
