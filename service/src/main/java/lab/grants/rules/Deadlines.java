package lab.grants.rules;

import java.time.LocalDate;

/**
 * RULE-05. The first day is the one after the event. Up to ten days are working days. More are calendar days, and if the
 * last one is a day off, the term ends on the next working day.
 */
public final class Deadlines {
    private static final int DECISION_DAYS = 30;
    private static final int HEARING_EXTENSION_DAYS = 15;
    private static final int CORRECTION_DAYS = 20;
    private static final int EXPLANATION_WORKING_DAYS = 10;
    private static final int REMINDER_WORKING_DAYS = 5;
    private static final int NOTICE_OF_DEFECTS_WORKING_DAYS = 3;
    private static final int INVITATION_WORKING_DAYS = 3;

    private final WorkingCalendar calendar;

    public Deadlines(WorkingCalendar calendar) {
        this.calendar = calendar;
    }

    /**
     * While the applicant corrects the application, the agency's time stands still. The law lets a hearing extend it, but
     * only once.
     */
    public LocalDate decision(LocalDate registeredOn, long pausedDays, boolean extended) {
        return calendar.notBefore(
                registeredOn.plusDays(DECISION_DAYS + pausedDays + (extended ? HEARING_EXTENSION_DAYS : 0)));
    }

    /** The last day to write about the defects of an application, or of its correction. */
    public LocalDate noticeOfDefects(LocalDate receivedOn) {
        return calendar.after(receivedOn, NOTICE_OF_DEFECTS_WORKING_DAYS);
    }

    /** The last day on which an invitation to explain still extends the term. */
    public LocalDate invitation(LocalDate decideBy) {
        return calendar.before(decideBy, INVITATION_WORKING_DAYS);
    }

    public LocalDate correction(LocalDate suspendedOn) {
        return calendar.notBefore(suspendedOn.plusDays(CORRECTION_DAYS));
    }

    public LocalDate explanation(LocalDate invitedOn) {
        return calendar.after(invitedOn, EXPLANATION_WORKING_DAYS);
    }

    public LocalDate reminder(LocalDate decideBy) {
        return calendar.before(decideBy, REMINDER_WORKING_DAYS);
    }
}
