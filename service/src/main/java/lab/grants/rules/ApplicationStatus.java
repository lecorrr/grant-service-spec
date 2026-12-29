package lab.grants.rules;

/** Where an application is. ApplicationStatusTest compares the moves with analysis/uml/states.puml. */
public enum ApplicationStatus {
    REGISTERED,
    IN_REVIEW,
    SUSPENDED,
    HEARING,
    AWAITING_DECISION,
    APPROVED,
    REFUSED,
    CLOSED;

    public boolean canBecome(ApplicationStatus next) {
        return switch (this) {
            case REGISTERED -> next == IN_REVIEW;
            case IN_REVIEW -> next == SUSPENDED || next == HEARING || next == AWAITING_DECISION;
            case SUSPENDED -> next == REGISTERED || next == CLOSED;
            case HEARING -> next == IN_REVIEW;
            case AWAITING_DECISION -> next == IN_REVIEW || next == APPROVED || next == REFUSED;
            case APPROVED, REFUSED, CLOSED -> false;
        };
    }
}
