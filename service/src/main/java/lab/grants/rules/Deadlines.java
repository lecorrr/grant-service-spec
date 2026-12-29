package lab.grants.rules;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/** RULE-05. Calendar days, and the first one is the day after the event. */
public final class Deadlines {
    private static final int DECISION_DAYS = 30;
    private static final int HEARING_EXTENSION_DAYS = 15;
    private static final int CORRECTION_DAYS = 20;
    private static final int EXPLANATION_DAYS = 10;
    private static final int REMINDER_DAYS = 5;

    private Deadlines() {}

    public static LocalDate decision(LocalDate registeredOn) {
        return registeredOn.plusDays(DECISION_DAYS);
    }

    /** While the applicant corrects the application, the agency's time stands still. */
    public static LocalDate afterPause(LocalDate decideBy, LocalDate suspendedOn, LocalDate correctedOn) {
        return decideBy.plusDays(ChronoUnit.DAYS.between(suspendedOn, correctedOn));
    }

    /** The law allows this once for each application. */
    public static LocalDate afterHearing(LocalDate decideBy) {
        return decideBy.plusDays(HEARING_EXTENSION_DAYS);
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
