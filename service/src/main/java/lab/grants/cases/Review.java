package lab.grants.cases;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

/** What a specialist concludes about an application. */
public sealed interface Review {
    record Approve() implements Review {}

    /** Something has to be corrected first. */
    record Suspend(List<Defect> defects) implements Review {
        public Suspend {
            defects = List.copyOf(defects);
            if (defects.isEmpty()) {
                throw new IllegalArgumentException("Nothing has to be corrected");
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

    enum Outcome {
        APPROVE,
        SUSPEND,
        REFUSE
    }

    /**
     * Something that the applicant has to correct.
     *
     * @param building the identifier of the one that the defect is about, if it is about a building and that has one
     */
    record Defect(DefectCode code, @Nullable String building, String what, String requirement, String howToFix) {

        public boolean isAboutTheSameAs(Defect other) {
            return code == other.code && Objects.equals(building, other.building);
        }

        Defect of(Submission.Building named) {
            return new Defect(code, named.identifier(), what, requirement, howToFix);
        }
    }

    enum DefectCode {
        HEAD,
        CONTACT,
        BUILDING,
        EQUIPMENT,
        MEETING;

        /** The others are about the application as a whole. */
        boolean isAboutABuilding() {
            return this == BUILDING || this == EQUIPMENT;
        }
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
