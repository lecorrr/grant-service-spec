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
    CLOSED,
    WITHDRAWN;

    public boolean canBecome(ApplicationStatus next) {
        return switch (this) {
            case REGISTERED -> next == IN_REVIEW || next == WITHDRAWN;
            case IN_REVIEW -> next == SUSPENDED || next == HEARING || next == AWAITING_DECISION || next == WITHDRAWN;
            case SUSPENDED -> next == REGISTERED || next == CLOSED || next == WITHDRAWN;
            case HEARING -> next == IN_REVIEW || next == WITHDRAWN;
            case AWAITING_DECISION -> next == IN_REVIEW || next == APPROVED || next == REFUSED || next == WITHDRAWN;
            case APPROVED, REFUSED, CLOSED, WITHDRAWN -> false;
        };
    }
}
