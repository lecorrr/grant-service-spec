package lab.grants.process;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.UUID;
import lab.grants.cases.Application;
import lab.grants.cases.Submission;
import lab.grants.rules.Deadlines;
import lab.grants.rules.Kyiv;
import org.operaton.bpm.engine.delegate.VariableScope;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;

/**
 * The variables of the process. The engine keeps them for years and shows them in Cockpit, so they are numbers, days and
 * codes. Whatever names a person is passed as transient and is never stored.
 */
final class Vars {
    static final String APPLICATION_ID = "applicationId";
    static final String REVIEW_OUTCOME = "reviewOutcome";
    static final String APPLICANT_HEARD = "applicantHeard";
    static final String DECISION_CONFIRMED = "decisionConfirmed";
    static final String CORRECTION_ENDS_AT = "correctionEndsAt";
    static final String EXPLANATION_ENDS_AT = "explanationEndsAt";
    static final String FOUND = "found";
    static final String STATE = "state";
    static final String LEGAL_FORM_CODE = "legalFormCode";
    static final String HEAD_MATCHES = "headMatches";

    static final String NEW_APPLICATION = "newApplication";
    static final String CONFIRMED_BY_LOGIN = "confirmedByLogin";
    static final String CONFIRMED_BY_NAME = "confirmedByName";

    private static final String FLOORS = "floors";
    private static final String PRICE_KOPECKS = "priceKopecks";
    private static final String DECIDE_BY = "decideBy";
    private static final String REMIND_AT = "remindAt";

    private Vars() {}

    /** What the decision tables need, and the days for the timers. */
    static VariableMap of(Application application, Submission submission) {
        return deadlines(application.decideBy())
                .putValue(APPLICATION_ID, application.id().toString())
                .putValue(FLOORS, submission.building().floors())
                .putValue(PRICE_KOPECKS, submission.price().kopecks());
    }

    static VariableMap deadlines(LocalDate decideBy) {
        return Variables.createVariables()
                .putValue(DECIDE_BY, date(Kyiv.endOf(decideBy)))
                .putValue(REMIND_AT, date(Kyiv.startOf(Deadlines.reminder(decideBy))));
    }

    static UUID applicationId(VariableScope scope) {
        return UUID.fromString((String) scope.getVariable(APPLICATION_ID));
    }

    /** The engine's timers understand java.util.Date and nothing newer. */
    static Date date(Instant moment) {
        return Date.from(moment);
    }
}
