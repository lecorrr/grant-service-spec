package lab.grants.process;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import lab.grants.cases.CompanyRegistry;
import lab.grants.cases.RegistryChecks;
import lab.grants.cases.RegistryChecks.Check;
import lab.grants.cases.RegistryReply;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.engine.ExternalTaskService;
import org.operaton.bpm.engine.externaltask.LockedExternalTask;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Takes the applications that wait for the register, one after the other. A task belongs to this worker while it is
 * locked. If the service dies with a question on the way, the lock runs out and the question is asked again.
 */
@Component
class RegistryWorker {
    private static final Logger LOG = LoggerFactory.getLogger(RegistryWorker.class);
    private static final String TOPIC = "edr-check";
    private static final String REGISTRY_UNAVAILABLE = "REGISTRY_UNAVAILABLE";
    /** For what is written to the database before and after the questions. */
    private static final Duration RESERVE = Duration.ofSeconds(10);

    private static final int ATTEMPTS = 3;
    private static final Duration BETWEEN_ATTEMPTS = Duration.ofMinutes(1);

    private final String name = "registry-worker-" + UUID.randomUUID();
    private final ExternalTaskService tasks;
    private final CompanyRegistry registry;
    private final RegistryChecks checks;
    private final TransactionTemplate transaction;

    RegistryWorker(
            ExternalTaskService tasks,
            CompanyRegistry registry,
            RegistryChecks checks,
            TransactionTemplate transaction) {
        this.tasks = tasks;
        this.registry = registry;
        this.checks = checks;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelayString = "${grants.edr.poll}")
    void work() {
        List<LockedExternalTask> next = fetch();
        while (!next.isEmpty()) {
            next.forEach(this::check);
            next = fetch();
        }
    }

    private List<LockedExternalTask> fetch() {
        return tasks.fetchAndLock(1, name)
                .topic(TOPIC, registry.longestWait().plus(RESERVE).toMillis())
                .variables(Vars.APPLICATION_ID)
                .execute();
    }

    private void check(LockedExternalTask task) {
        UUID applicationId = UUID.fromString((String) task.getVariables().get(Vars.APPLICATION_ID));
        try {
            Check check = checks.begin(applicationId);
            RegistryReply reply = registry.ask(check.associationCode(), checks.requestsOf(check));
            transaction.executeWithoutResult(status -> {
                checks.finish(check, reply);
                goOn(task, check, reply);
            });
        } catch (RuntimeException e) {
            giveBack(task, applicationId, e);
        }
    }

    private void goOn(LockedExternalTask task, Check check, RegistryReply reply) {
        switch (reply) {
            case RegistryReply.Found found ->
                tasks.complete(
                        task.getId(),
                        name,
                        answer(true, found.state(), found.legalFormCode(), found.isLedBy(check.head())));
            // The variables of an earlier answer would otherwise stay.
            case RegistryReply.NotFound notFound -> tasks.complete(task.getId(), name, answer(false, null, null, null));
            case RegistryReply.Unavailable unavailable ->
                tasks.handleBpmnError(task.getId(), name, REGISTRY_UNAVAILABLE);
        }
    }

    private static VariableMap answer(
            boolean found, @Nullable Integer state, @Nullable String legalFormCode, @Nullable Boolean headMatches) {
        return Variables.createVariables()
                .putValue(Vars.FOUND, found)
                .putValue(Vars.STATE, state)
                .putValue(Vars.LEGAL_FORM_CODE, legalFormCode)
                .putValue(Vars.HEAD_MATCHES, headMatches);
    }

    /** One application that breaks the worker must not stop the others. After the last attempt it waits for a new start. */
    private void giveBack(LockedExternalTask task, UUID applicationId, RuntimeException e) {
        int left = (task.getRetries() == null ? ATTEMPTS : task.getRetries()) - 1;
        LOG.error("The check of application {} failed, attempts left: {}", applicationId, left, e);
        tasks.handleFailure(task.getId(), name, e.getClass().getSimpleName(), left, BETWEEN_ATTEMPTS.toMillis());
    }
}
