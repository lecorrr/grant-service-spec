package lab.grants.cases;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import lab.grants.rules.Money;
import lab.grants.rules.PersonName;
import org.jspecify.annotations.Nullable;

/** What an applicant filled in. */
public record Submission(PersonName head, Contact contact, List<Building> buildings, Meeting meeting)
        implements Serializable {

    public Submission {
        buildings = List.copyOf(buildings);
        if (buildings.isEmpty()) {
            throw new IllegalArgumentException("An application is about a building");
        }
        long named = buildings.stream()
                .map(Building::identifier)
                .filter(Objects::nonNull)
                .distinct()
                .count();
        if (buildings.size() > 1 && named < buildings.size()) {
            throw new IllegalArgumentException("Several buildings are told apart by their identifiers");
        }
    }

    public record Contact(String email, String phone) implements Serializable {
        /** Must not get into the log, whoever prints it. */
        @Override
        public String toString() {
            return "Contact[...]";
        }
    }

    /** The identifier is absent where the community has not entered the building into the register. */
    public record Building(
            @Nullable String identifier,
            String address,
            int floors,
            int apartments,
            int lifts,
            List<Equipment> equipment)
            implements Serializable {

        public Building {
            equipment = List.copyOf(equipment);
        }

        public Money price() {
            return equipment.stream()
                    .map(item -> item.price().times(item.quantity()))
                    .reduce(new Money(0), Money::plus);
        }

        public boolean hasGenerator() {
            return equipment.stream().anyMatch(item -> item.kind() == EquipmentKind.GENERATOR);
        }
    }

    public record Equipment(EquipmentKind kind, String name, int quantity, Money price) implements Serializable {}

    public enum EquipmentKind {
        INVERTER,
        BATTERY,
        GENERATOR,
        AUTOMATION,
        INSTALLATION
    }

    /** The meeting where the co-owners decided to buy the equipment. */
    public record Meeting(String number, LocalDate heldOn) implements Serializable {}
}
