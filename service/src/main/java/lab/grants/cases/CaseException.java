package lab.grants.cases;

import java.util.Collections;
import java.util.SortedMap;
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
        private final boolean againAfterApproval;

        ActiveApplicationExists(String number, boolean againAfterApproval) {
            super(number + " is still active");
            this.number = number;
            this.againAfterApproval = againAfterApproval;
        }

        public String number() {
            return number;
        }

        /** Whether an approval of it opens the way for the next one, as a refusal always does. */
        public boolean againAfterApproval() {
            return againAfterApproval;
        }
    }

    /** The only building has no identifier, and this association got money for another one before. Or for the same. */
    public static final class BuildingNotNamed extends CaseException {
        private static final long serialVersionUID = 1;

        BuildingNotNamed() {
            super("nobody can tell the building from those that were paid for");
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
        private final String address;
        private final String number;

        BuildingAlreadyFunded(String address, String number) {
            super("a building got its money by " + number);
            this.address = address;
            this.number = number;
        }

        public String address() {
            return address;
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

    /** Defects that this applicant cannot be told about. */
    public static final class UnfitDefects extends CaseException {
        private static final long serialVersionUID = 1;
        private final transient SortedMap<Integer, Reason> reasons;

        public enum Reason {
            NOT_ABOUT_A_BUILDING,
            BUILDING_NOT_NAMED,
            BUILDING_NOT_IN_THE_APPLICATION,
            TWICE,
            /** The law stops the agency's clock only once for the same defect. */
            TOLD_BEFORE
        }

        UnfitDefects(SortedMap<Integer, Reason> reasons) {
            super("defects by their places: " + reasons);
            this.reasons = Collections.unmodifiableSortedMap(reasons);
        }

        /** By the places in the list, from zero on. */
        public SortedMap<Integer, Reason> reasons() {
            return reasons;
        }
    }
}
