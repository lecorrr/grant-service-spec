package lab.grants.cases;

import java.time.LocalDate;
import lab.grants.rules.Deadlines;
import org.jspecify.annotations.Nullable;

/**
 * The last days on which the agency still writes in time: about defects, and that it is about to refuse. They are there
 * while the application is with the specialist, and the second one only until the term has been extended.
 */
public record NoticeDays(
        @Nullable LocalDate suspendBy, @Nullable LocalDate inviteBy) {
    private static final NoticeDays NONE = new NoticeDays(null, null);

    static NoticeDays of(Application application, LocalDate receivedOn, Deadlines deadlines) {
        return switch (application.status()) {
            case REGISTERED, IN_REVIEW ->
                new NoticeDays(
                        deadlines.noticeOfDefects(receivedOn),
                        application.extendedOn() == null ? deadlines.invitation(application.decideBy()) : null);
            case SUSPENDED, HEARING, AWAITING_DECISION, APPROVED, REFUSED, CLOSED, WITHDRAWN -> NONE;
        };
    }
}
