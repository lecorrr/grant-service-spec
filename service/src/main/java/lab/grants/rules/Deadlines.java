package lab.grants.rules;

import java.time.LocalDate;

/** RULE-05. Calendar days, and the first one is the day after the event. */
public final class Deadlines {
    private static final int DECISION_DAYS = 30;
    private static final int HEARING_EXTENSION_DAYS = 15;
    private static final int CORRECTION_DAYS = 20;
    private static final int EXPLANATION_DAYS = 10;
    private static final int REMINDER_DAYS = 5;

    private Deadlines() {}

    /**
     * While the applicant corrects the application, the agency's time stands still. The law lets a hearing extend it, but
     * only once.
     */
    public static LocalDate decision(LocalDate registeredOn, long pausedDays, boolean heard) {
        return registeredOn.plusDays(DECISION_DAYS + pausedDays + (heard ? HEARING_EXTENSION_DAYS : 0));
    }

    public static LocalDate correction(LocalDate suspendedOn) {
        return suspendedOn.plusDays(CORRECTION_DAYS);
    }

    public static LocalDate explanation(LocalDate invitedOn) {
        return invitedOn.plusDays(EXPLANATION_DAYS);
    }

    public static LocalDate reminder(LocalDate decideBy) {
        return decideBy.minusDays(REMINDER_DAYS);
    }
}
