package lab.grants.process;

import java.time.LocalDate;
import java.util.Objects;
import lab.grants.cases.Programme;
import org.operaton.bpm.dmn.engine.DmnDecisionRuleResult;
import org.operaton.bpm.engine.DecisionService;
import org.operaton.bpm.engine.variable.Variables;
import org.springframework.stereotype.Component;

/** Asks the table of editions that the amount is counted by, so a new order is one more row there and nothing here. */
@Component
class ProgrammeEditions implements Programme {
    private final DecisionService tables;

    ProgrammeEditions(DecisionService tables) {
        this.tables = tables;
    }

    @Override
    public int mostBuildings(LocalDate registeredOn) {
        return Objects.requireNonNull(edition(registeredOn).<Integer>getEntry("mostBuildings"));
    }

    @Override
    public boolean againAfterApproval(LocalDate registeredOn) {
        return Objects.requireNonNull(edition(registeredOn).<Boolean>getEntry("againAfterApproval"));
    }

    private DmnDecisionRuleResult edition(LocalDate registeredOn) {
        return tables.evaluateDecisionTableByKey(
                        "programme-edition",
                        Variables.createVariables().putValue(Vars.REGISTERED_ON, registeredOn.toString()))
                .getSingleResult();
    }
}
