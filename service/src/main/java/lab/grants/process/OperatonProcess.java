package lab.grants.process;

import java.util.Date;
import lab.grants.cases.Application;
import lab.grants.cases.ApplicationProcess;
import lab.grants.cases.LaterTerms;
import lab.grants.cases.NewApplication;
import lab.grants.cases.Review;
import lab.grants.cases.Staff;
import lab.grants.cases.Submission;
import lab.grants.cases.Terms;
import lab.grants.rules.Kyiv;
import org.operaton.bpm.engine.ManagementService;
import org.operaton.bpm.engine.OptimisticLockingException;
import org.operaton.bpm.engine.RuntimeService;
import org.operaton.bpm.engine.TaskService;
import org.operaton.bpm.engine.runtime.MessageCorrelationBuilder;
import org.operaton.bpm.engine.runtime.ProcessInstance;
import org.operaton.bpm.engine.task.Task;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** An application's number is the business key of its process: this is how both find each other, and how people do. */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class OperatonProcess implements ApplicationProcess {
    private final RuntimeService runtime;
    private final TaskService tasks;
    private final ManagementService timers;
    private final Terms terms;

    OperatonProcess(RuntimeService runtime, TaskService tasks, ManagementService timers, Terms terms) {
        this.runtime = runtime;
        this.tasks = tasks;
        this.timers = timers;
        this.terms = terms;
    }

    @Override
    public void submitted(NewApplication application) {
        runtime.createMessageCorrelation("application-submitted")
                .setVariable(Vars.NEW_APPLICATION, Variables.untypedValue(application, true))
                .correlateStartMessage();
    }

    @Override
    public void corrected(Application application, Submission submission) {
        send(message("application-corrected", application)
                .setVariables(Vars.of(application, submission, terms.deadlines())));
    }

    @Override
    public void explained(Application application) {
        send(message("explanations-received", application));
    }

    @Override
    public void withdrawn(Application application) {
        send(message("application-withdrawn", application));
    }

    @Override
    public void reviewed(Application application, Review.Outcome outcome, boolean applicantHeard) {
        complete(
                "review-application",
                application,
                Variables.createVariables()
                        .putValue(Vars.REVIEW_OUTCOME, outcome.name())
                        .putValue(Vars.APPLICANT_HEARD, applicantHeard));
    }

    @Override
    public void confirmed(Application application, Staff head) {
        complete(
                "confirm-decision",
                application,
                Variables.createVariables()
                        .putValue(Vars.DECISION_CONFIRMED, true)
                        .putValueTyped(Vars.CONFIRMED_BY_LOGIN, Variables.stringValue(head.login(), true))
                        .putValueTyped(Vars.CONFIRMED_BY_NAME, Variables.stringValue(head.name(), true)));
    }

    @Override
    public void returned(Application application) {
        complete("confirm-decision", application, Variables.createVariables().putValue(Vars.DECISION_CONFIRMED, false));
    }

    /** Each timer and each task has read its day once, when the application came to them, so they are told again. */
    @Override
    public void termsMoved(Application application, LaterTerms later) {
        ProcessInstance instance = runtime.createProcessInstanceQuery()
                .processInstanceBusinessKey(application.number())
                .singleResult();
        if (instance == null) {
            throw new IllegalStateException(application.number() + " has no process");
        }
        String id = instance.getProcessInstanceId();
        runtime.setVariables(id, Vars.later(later, terms.deadlines()));
        timers.createJobQuery()
                .processInstanceId(id)
                .timers()
                .list()
                .forEach(timer -> timers.recalculateJobDuedate(timer.getId(), true));
        if (later.decideBy() != null) {
            Date dueDate = Vars.date(Kyiv.endOf(later.decideBy()));
            tasks.createTaskQuery()
                    .processInstanceId(id)
                    .list()
                    .forEach(task -> tasks.setDueDate(task.getId(), dueDate));
        }
    }

    private MessageCorrelationBuilder message(String name, Application application) {
        return runtime.createMessageCorrelation(name).processInstanceBusinessKey(application.number());
    }

    private static void send(MessageCorrelationBuilder message) {
        unlessSomebodyWasFaster(message::correlate);
    }

    private void complete(String step, Application application, VariableMap variables) {
        Task task = tasks.createTaskQuery()
                .processInstanceBusinessKey(application.number())
                .taskDefinitionKey(step)
                .singleResult();
        if (task == null) {
            throw new IllegalStateException(application.number() + " has no task " + step);
        }
        unlessSomebodyWasFaster(() -> tasks.complete(task.getId(), variables));
    }

    /** The engine notices when a timer has moved the same application in the meantime. Then nothing has happened here. */
    private static void unlessSomebodyWasFaster(Runnable command) {
        try {
            command.run();
        } catch (OptimisticLockingException e) {
            throw new OptimisticLockingFailureException("The application has gone on in the same moment", e);
        }
    }
}
