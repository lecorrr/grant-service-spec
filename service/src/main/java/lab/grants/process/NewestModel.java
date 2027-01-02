package lab.grants.process;

import java.util.UUID;
import lab.grants.cases.CaseSteps;
import lab.grants.cases.Terms;
import org.operaton.bpm.engine.RepositoryService;
import org.operaton.bpm.engine.RuntimeService;
import org.operaton.bpm.engine.migration.MigrationPlan;
import org.operaton.bpm.engine.runtime.ProcessInstance;
import org.operaton.bpm.engine.variable.VariableMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Every start moves the applications under way to the newest model, so a right that came with it is theirs, too. The
 * engine looks for the step at which an application waits by its id, so such a step never changes it. This comes before
 * anything else that a start does, because the rest knows only the newest model.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
class NewestModel implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(NewestModel.class);
    private static final String MODEL = "grant-application";

    private final RepositoryService models;
    private final RuntimeService runtime;
    private final CaseSteps steps;
    private final Terms terms;
    private final TransactionTemplate transaction;

    NewestModel(
            RepositoryService models,
            RuntimeService runtime,
            CaseSteps steps,
            Terms terms,
            TransactionTemplate transaction) {
        this.models = models;
        this.runtime = runtime;
        this.steps = steps;
        this.terms = terms;
        this.transaction = transaction;
    }

    /** An application that cannot move goes on as before, and the others move without it. */
    @Override
    public void run(ApplicationArguments arguments) {
        String newest = models.createProcessDefinitionQuery()
                .processDefinitionKey(MODEL)
                .latestVersion()
                .singleResult()
                .getId();
        int moved = 0;
        for (ProcessInstance instance :
                runtime.createProcessInstanceQuery().processDefinitionKey(MODEL).list()) {
            if (instance.getProcessDefinitionId().equals(newest)) {
                continue;
            }
            try {
                transaction.executeWithoutResult(status -> move(instance, newest));
                moved++;
            } catch (RuntimeException e) {
                LOG.error("{} stays with the model of an older version", instance.getBusinessKey(), e);
            }
        }
        LOG.info("{} applications have moved to the newest model", moved);
    }

    // The engine recommends a batch instead. It would run beside the timers, and nobody could say when it is over.
    @SuppressWarnings("deprecation")
    private void move(ProcessInstance instance, String newest) {
        String id = instance.getProcessInstanceId();
        UUID applicationId = UUID.fromString((String) runtime.getVariable(id, Vars.APPLICATION_ID));
        VariableMap variables = Vars.of(steps.lock(applicationId), terms.deadlines());
        MigrationPlan plan = runtime.createMigrationPlan(instance.getProcessDefinitionId(), newest)
                .mapEqualActivities()
                .build();
        runtime.newMigration(plan).processInstanceIds(id).execute();
        // What the older version did not write, because its model had no use for it.
        variables.keySet().removeAll(runtime.getVariables(id).keySet());
        runtime.setVariables(id, variables);
    }
}
