package lab.grants.process;

import lab.grants.cases.CaseSteps;
import org.operaton.bpm.engine.delegate.DelegateExecution;

/** How many times the loops of the model go round, for example ${caseBuildings.unanswered(execution) > 0}. */
public final class CaseBuildings {
    private final CaseSteps steps;

    CaseBuildings(CaseSteps steps) {
        this.steps = steps;
    }

    public int count(DelegateExecution execution) {
        return steps.countBuildings(Vars.applicationId(execution));
    }

    public int unanswered(DelegateExecution execution) {
        return steps.countUnansweredBuildings(Vars.applicationId(execution));
    }
}
