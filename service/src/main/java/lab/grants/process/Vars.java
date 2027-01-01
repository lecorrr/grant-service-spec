package lab.grants.process;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.UUID;
import lab.grants.cases.Application;
import lab.grants.cases.BuildingOutcome;
import lab.grants.cases.LaterTerms;
import lab.grants.cases.Submission;
import lab.grants.rules.Deadlines;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.engine.delegate.VariableScope;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;

/**
 * The variables of the process. The engine keeps them for years and shows them in Cockpit, so they are numbers, days and
 * codes. Whatever names a person is passed as transient and is never stored.
 */
final class Vars {
    static final String APPLICATION_ID = "applicationId";
    static final String REGISTERED_ON = "registeredOn";
    static final String GENERATOR = "generator";
    static final String REVIEW_OUTCOME = "reviewOutcome";
    static final String APPLICANT_HEARD = "applicantHeard";
    static final String DECISION_CONFIRMED = "decisionConfirmed";
    static final String CORRECTION_ENDS_AT = "correctionEndsAt";
    static final String EXPLANATION_ENDS_AT = "explanationEndsAt";
    static final String FOUND = "found";
    static final String STATE = "state";
    static final String LEGAL_FORM_CODE = "legalFormCode";
    static final String HEAD_MATCHES = "headMatches";
    static final String BUILDING_OUTCOME = "buildingOutcome";
    static final String REGISTER_FLOORS = "registerFloors";

    static final String NEW_APPLICATION = "newApplication";
    static final String CONFIRMED_BY_LOGIN = "confirmedByLogin";
    static final String CONFIRMED_BY_NAME = "confirmedByName";

    private static final String FLOORS = "floors";
    private static final String PRICE_KOPECKS = "priceKopecks";
    private static final String DECIDE_BY = "decideBy";
    private static final String REMIND_AT = "remindAt";

    private Vars() {}

    /** What the decision tables need, and the days for the timers. About a corrected building nothing is known yet. */
    static VariableMap of(Application application, Submission submission, Deadlines deadlines) {
        Submission.Building building = submission.buildings().getFirst();
        BuildingOutcome outcome = building.identifier() == null ? BuildingOutcome.NOT_ASKED : BuildingOutcome.SILENT;
        VariableMap variables = decision(application.decideBy(), deadlines)
                .putValue(APPLICATION_ID, application.id().toString())
                .putValue(REGISTERED_ON, application.registeredOn().toString())
                .putValue(FLOORS, building.floors())
                .putValue(GENERATOR, building.hasGenerator())
                .putValue(PRICE_KOPECKS, building.price().kopecks());
        variables.putAll(buildingAnswer(outcome, null));
        return variables;
    }

    /** The floors are those that the money may be counted by. */
    static VariableMap buildingAnswer(BuildingOutcome outcome, @Nullable Integer registerFloors) {
        return Variables.createVariables()
                .putValue(BUILDING_OUTCOME, outcome.name())
                .putValue(REGISTER_FLOORS, registerFloors);
    }

    static VariableMap decision(LocalDate decideBy, Deadlines deadlines) {
        return Variables.createVariables()
                .putValue(DECIDE_BY, date(Kyiv.endOf(decideBy)))
                .putValue(REMIND_AT, date(Kyiv.startOf(deadlines.reminder(decideBy))));
    }

    static VariableMap later(LaterTerms later, Deadlines deadlines) {
        VariableMap variables = Variables.createVariables();
        if (later.correctBy() != null) {
            variables.putValue(CORRECTION_ENDS_AT, date(Kyiv.endOf(later.correctBy())));
        }
        if (later.explainBy() != null) {
            variables.putValue(EXPLANATION_ENDS_AT, date(Kyiv.endOf(later.explainBy())));
        }
        if (later.decideBy() != null) {
            variables.putAll(decision(later.decideBy(), deadlines));
        }
        return variables;
    }

    static UUID applicationId(VariableScope scope) {
        return UUID.fromString((String) scope.getVariable(APPLICATION_ID));
    }

    /** The engine's timers understand java.util.Date and nothing newer. */
    static Date date(Instant moment) {
        return Date.from(moment);
    }
}
