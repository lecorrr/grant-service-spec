package lab.grants.cases;

import lab.grants.rules.Money;

/** How much the programme pays, and why this much. The rules are in grant-amount.dmn. */
public record Calculation(Floors floors, Money price, int sharePercent, Money cap, Money amount) {
    /** The register's floors count, and those of the application where the register names none. */
    public record Floors(int number, Source source) {}

    public enum Source {
        REGISTER,
        APPLICATION
    }
}
