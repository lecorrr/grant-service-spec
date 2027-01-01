package lab.grants.cases;

import java.util.Set;
import lab.grants.rules.ApplicationStatus;

/** Why a request is turned down. The web layer gives every reason its code and its words. */
public abstract sealed class CaseException extends RuntimeException {
    private static final long serialVersionUID = 1;

    private CaseException(String message) {
        super(message);
    }

    /** There is no such application, or it belongs to somebody else. The caller never learns which. */
    public static final class NotFound extends CaseException {
        private static final long serialVersionUID = 1;

        NotFound() {
            super("no such application for this caller");
        }
    }

    public static final class WrongStatus extends CaseException {
        private static final long serialVersionUID = 1;
        private final ApplicationStatus status;

        WrongStatus(String number, ApplicationStatus status) {
            super(number + " is " + status);
            this.status = status;
        }

        public ApplicationStatus status() {
            return status;
        }
    }

    public static final class ActiveApplicationExists extends CaseException {
        private static final long serialVersionUID = 1;
        private final String number;

        ActiveApplicationExists(String number) {
            super(number + " is still active");
            this.number = number;
        }

        public String number() {
            return number;
        }
    }

    public static final class TooManyBuildings extends CaseException {
        private static final long serialVersionUID = 1;
        private final int most;

        TooManyBuildings(int most) {
            super("not more than " + most + " by the edition of this application");
            this.most = most;
        }

        public int most() {
            return most;
        }
    }

    /** The key of an earlier application came with another content. */
    public static final class SubmissionKeyReused extends CaseException {
        private static final long serialVersionUID = 1;

        SubmissionKeyReused(String number) {
            super("the key belongs to " + number);
        }
    }

    public static final class BuildingAlreadyFunded extends CaseException {
        private static final long serialVersionUID = 1;
        private final String number;

        BuildingAlreadyFunded(String number) {
            super("the building got its money by " + number);
            this.number = number;
        }

        /** Of the application that the money was given by. */
        public String number() {
            return number;
        }
    }

    public static final class ReviewerCannotConfirm extends CaseException {
        private static final long serialVersionUID = 1;

        ReviewerCannotConfirm(String number) {
            super(number + " was reviewed by the same person");
        }
    }

    /** The applicant was sent back for these once already. */
    public static final class RepeatedDefects extends CaseException {
        private static final long serialVersionUID = 1;
        private final transient Set<Review.DefectCode> codes;

        RepeatedDefects(Set<Review.DefectCode> codes) {
            super("told before: " + codes);
            this.codes = Set.copyOf(codes);
        }

        public Set<Review.DefectCode> codes() {
            return codes;
        }
    }
}
