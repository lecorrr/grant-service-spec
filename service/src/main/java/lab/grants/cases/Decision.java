package lab.grants.cases;

import java.time.LocalDate;
import lab.grants.rules.Money;

/** What the agency decided. Once it has a number, nobody can change it. */
public sealed interface Decision {
    String number();

    LocalDate decidedOn();

    record Approved(String number, LocalDate decidedOn, Money amount) implements Decision {}

    record Refused(String number, LocalDate decidedOn, Review.Ground ground) implements Decision {}
}
