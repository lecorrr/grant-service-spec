package lab.grants.cases;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/** What a specialist concludes about an application. */
public sealed interface Review {
    record Approve() implements Review {}

    /** Something has to be corrected first. */
    record Suspend(List<Defect> defects) implements Review {
        public Suspend {
            defects = List.copyOf(defects);
            if (defects.isEmpty() || codesOf(defects).size() < defects.size()) {
                throw new IllegalArgumentException("At least one defect, and each only once");
            }
        }
    }

    record Refuse(Ground ground) implements Review {}

    /** The words for the database, the process and the API. */
    default Outcome outcome() {
        return switch (this) {
            case Approve approve -> Outcome.APPROVE;
            case Suspend suspend -> Outcome.SUSPEND;
            case Refuse refuse -> Outcome.REFUSE;
        };
    }

    static Set<DefectCode> codesOf(List<Defect> defects) {
        Set<DefectCode> codes = EnumSet.noneOf(DefectCode.class);
        defects.forEach(defect -> codes.add(defect.code()));
        return codes;
    }

    enum Outcome {
        APPROVE,
        SUSPEND,
        REFUSE
    }

    record Defect(DefectCode code, String what, String requirement, String howToFix) {}

    enum DefectCode {
        HEAD,
        CONTACT,
        BUILDING,
        EQUIPMENT,
        MEETING
    }

    /** Why the agency refuses. */
    record Ground(GroundCode code, String text) {}

    enum GroundCode {
        NOT_IN_REGISTRY,
        NOT_ACTIVE,
        NOT_AN_ASSOCIATION,
        BUILDING_ALREADY_FUNDED,
        FALSE_DATA,
        EQUIPMENT_NOT_ELIGIBLE
    }

    /** A review as it was written down. */
    record Entry(
            long id,
            Instant reviewedAt,
            Staff reviewer,
            Review review,
            @Nullable String comment) {}
}
