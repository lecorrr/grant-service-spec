package lab.grants.process;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import lab.grants.cases.Application;
import lab.grants.cases.BuildingFinding;
import lab.grants.cases.BuildingOutcome;
import lab.grants.cases.Calculation;
import lab.grants.cases.CaseSteps;
import lab.grants.cases.Finding;
import lab.grants.cases.NewApplication;
import lab.grants.cases.Staff;
import lab.grants.cases.Terms;
import lab.grants.rules.Kyiv;
import lab.grants.rules.Money;
import org.operaton.bpm.dmn.engine.DmnDecisionResult;
import org.operaton.bpm.dmn.engine.DmnDecisionResultEntries;
import org.operaton.bpm.engine.delegate.DelegateExecution;
import org.operaton.bpm.engine.delegate.ExecutionListener;
import org.operaton.bpm.engine.delegate.JavaDelegate;
import org.operaton.bpm.engine.delegate.TaskListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The process calls its steps by the names of these beans, for example ${registerApplication}. */
@Configuration(proxyBeanMethods = false)
class ProcessSteps {
    /** Where the engine leaves the result of a decision table for the listeners of the same step. */
    private static final String DECISION_RESULT = "decisionResult";

    @Bean
    JavaDelegate registerApplication(CaseSteps steps, Terms terms) {
        return execution -> {
            NewApplication submitted = (NewApplication) execution.getVariable(Vars.NEW_APPLICATION);
            Application application = steps.register(submitted);
            execution.setProcessBusinessKey(application.number());
            execution.setVariables(Vars.of(application, terms.deadlines()));
        };
    }

    @Bean
    ExecutionListener rememberFindings(CaseSteps steps) {
        return execution -> {
            steps.rememberFindings(Vars.applicationId(execution), findings(execution, Finding::valueOf));
        };
    }

    /** What the model asks about the buildings of an application. */
    @Bean
    CaseBuildings caseBuildings(CaseSteps steps) {
        return new CaseBuildings(steps);
    }

    /** The engine counts the turns of a loop from zero. */
    @Bean
    ExecutionListener takeBuilding(CaseSteps steps) {
        return execution -> {
            int place = (Integer) execution.getVariable("loopCounter") + 1;
            execution.setVariablesLocal(Vars.of(place, steps.building(Vars.applicationId(execution), place)));
        };
    }

    @Bean
    ExecutionListener rememberBuildingFindings(CaseSteps steps) {
        return execution -> {
            BuildingOutcome outcome = BuildingOutcome.valueOf((String) execution.getVariable(Vars.BUILDING_OUTCOME));
            steps.rememberBuildingFindings(
                    Vars.applicationId(execution),
                    place(execution),
                    outcome,
                    findings(execution, BuildingFinding::valueOf));
        };
    }

    @Bean
    ExecutionListener rememberAmount(CaseSteps steps) {
        return execution -> {
            DmnDecisionResultEntries amount = decisionResult(execution).getSingleResult();
            Money price = new Money((Long) execution.getVariable(Vars.PRICE_KOPECKS));
            steps.rememberCalculation(
                    Vars.applicationId(execution),
                    place(execution),
                    new Calculation(
                            new Calculation.Floors(
                                    amount.<Integer>getEntry("countedFloors"),
                                    Calculation.Source.valueOf(amount.getEntry("floorsSource"))),
                            LocalDate.parse(amount.<String>getEntry("edition")),
                            price,
                            amount.<Integer>getEntry("sharePercent"),
                            Money.ofHryvnias(amount.<Long>getEntry("capUah")),
                            Money.ofHryvnias(amount.<Long>getEntry("amountUah"))));
        };
    }

    @Bean
    TaskListener caseReachedSpecialist(CaseSteps steps) {
        return task -> steps.reachSpecialist(Vars.applicationId(task));
    }

    @Bean
    TaskListener caseReachedHead(CaseSteps steps) {
        return task -> steps.reachHead(Vars.applicationId(task));
    }

    @Bean
    JavaDelegate notifyDefects(CaseSteps steps) {
        return execution -> execution.setVariable(
                Vars.CORRECTION_ENDS_AT, Vars.date(Kyiv.endOf(steps.suspend(Vars.applicationId(execution)))));
    }

    @Bean
    JavaDelegate closeApplication(CaseSteps steps) {
        return execution -> steps.close(Vars.applicationId(execution));
    }

    @Bean
    JavaDelegate withdrawApplication(CaseSteps steps) {
        return execution -> steps.withdraw(Vars.applicationId(execution));
    }

    @Bean
    JavaDelegate inviteExplanations(CaseSteps steps, Terms terms) {
        return execution -> {
            CaseSteps.Invitation invitation = steps.inviteToExplain(Vars.applicationId(execution));
            execution.setVariables(Vars.decision(invitation.decideBy(), terms.deadlines()));
            execution.setVariable(Vars.EXPLANATION_ENDS_AT, Vars.date(Kyiv.endOf(invitation.explainBy())));
        };
    }

    @Bean
    JavaDelegate issueDecision(CaseSteps steps) {
        return execution -> steps.decide(Vars.applicationId(execution), confirmedBy(execution));
    }

    @Bean
    JavaDelegate notifyDecision(CaseSteps steps) {
        return execution -> steps.announceDecision(Vars.applicationId(execution));
    }

    @Bean
    JavaDelegate remindResponsible(CaseSteps steps) {
        return execution -> steps.remind(Vars.applicationId(execution));
    }

    private static int place(DelegateExecution execution) {
        return (Integer) execution.getVariable(Vars.BUILDING);
    }

    private static <T> List<T> findings(DelegateExecution execution, Function<String, T> named) {
        return decisionResult(execution).stream()
                .map(rule -> named.apply(rule.getSingleEntry()))
                .toList();
    }

    private static DmnDecisionResult decisionResult(DelegateExecution execution) {
        return (DmnDecisionResult) execution.getVariable(DECISION_RESULT);
    }

    /** Only the API says who confirms. A task completed past it, for example in Tasklist, gets no further than here. */
    private static Staff confirmedBy(DelegateExecution execution) {
        if (execution.getVariable(Vars.CONFIRMED_BY_LOGIN) instanceof String login
                && execution.getVariable(Vars.CONFIRMED_BY_NAME) instanceof String name) {
            return new Staff(login, name);
        }
        UUID id = Vars.applicationId(execution);
        throw new IllegalStateException("Nobody has confirmed the decision about " + id);
    }
}
