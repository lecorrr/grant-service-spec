package lab.grants.cases;

import java.time.LocalDate;
import java.util.List;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;

/** What the agency decided. Once it has a number, nobody can change it. */
public sealed interface Decision {
    String number();

    LocalDate decidedOn();

    /** There is one decision for an application, and every building of it gets its own sum. */
    record Approved(String number, LocalDate decidedOn, List<FundedBuilding> buildings) implements Decision {
        public Approved {
            buildings = List.copyOf(buildings);
        }

        public Money amount() {
            return buildings.stream().map(FundedBuilding::amount).reduce(new Money(0), Money::plus);
        }
    }

    record Refused(String number, LocalDate decidedOn, Review.Ground ground) implements Decision {}

    record FundedBuilding(@Nullable String identifier, String address, Money amount) {}

    /** What an association got for a building, and the number of the application that it had asked in. */
    record Grant(String applicationNumber, FundedBuilding building) {}
}
