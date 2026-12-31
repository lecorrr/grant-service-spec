package lab.registers;

import org.jspecify.annotations.Nullable;

/** One building in the register. Where a community has not entered the floors, there are none. */
public record Building(
        String identifier,
        Status status,
        String address,
        @Nullable Integer floorsAboveGround) {

    /** A building that was divided or merged keeps its record, but nobody lives by it any more. */
    public enum Status {
        ACTIVE,
        CANCELLED
    }

    /** A building that nothing is wrong with. */
    public static Building active(String identifier, String address, int floorsAboveGround) {
        return new Building(identifier, Status.ACTIVE, address, floorsAboveGround);
    }

    public Building cancelled() {
        return new Building(identifier, Status.CANCELLED, address, floorsAboveGround);
    }

    public Building withFloors(int above) {
        return new Building(identifier, status, address, above);
    }

    public Building withoutFloors() {
        return new Building(identifier, status, address, null);
    }
}
