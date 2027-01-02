package lab.grants.process;

import lab.grants.cases.CompanyRegistry;
import lab.grants.cases.RegistryChecks;
import lab.grants.cases.RegistryChecks.Check;
import lab.grants.cases.RegistryReply;
import org.jspecify.annotations.Nullable;
import org.operaton.bpm.engine.ExternalTaskService;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Asks ЄДР about the applications that wait for it. */
@Component
class RegistryWorker {
    private static final String REGISTRY_UNAVAILABLE = "REGISTRY_UNAVAILABLE";

    private final ExternalTaskQueue queue;
    private final CompanyRegistry registry;
    private final RegistryChecks checks;
    private final TransactionTemplate transaction;

    RegistryWorker(
            ExternalTaskService tasks,
            CompanyRegistry registry,
            RegistryChecks checks,
            TransactionTemplate transaction,
            ApplicationAvailability service) {
        this.queue = new ExternalTaskQueue(tasks, "edr-check", registry.longestWait(), service);
        this.registry = registry;
        this.checks = checks;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelayString = "${grants.edr.poll}")
    void work() {
        queue.forEach(this::check);
    }

    private void check(ExternalTaskQueue.Waiting application) {
        Check check = checks.begin(application.applicationId());
        RegistryReply reply = registry.ask(check.associationCode(), checks.requestsOf(check));
        transaction.executeWithoutResult(status -> {
            checks.finish(check, reply);
            goOn(application, check, reply);
        });
    }

    private static void goOn(ExternalTaskQueue.Waiting application, Check check, RegistryReply reply) {
        switch (reply) {
            case RegistryReply.Found found ->
                application.goOn(answer(true, found.state(), found.legalFormCode(), found.isLedBy(check.head())));
            // The variables of an earlier answer would otherwise stay.
            case RegistryReply.NotFound notFound -> application.goOn(answer(false, null, null, null));
            case RegistryReply.Unavailable unavailable -> application.goOnWithError(REGISTRY_UNAVAILABLE);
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
}
