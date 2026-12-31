package lab.grants.process;

import lab.grants.cases.BuildingChecks;
import lab.grants.cases.BuildingChecks.Check;
import lab.grants.cases.BuildingOutcome;
import lab.grants.cases.BuildingRegistry;
import lab.grants.cases.BuildingReply;
import org.operaton.bpm.engine.ExternalTaskService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Asks the buildings register about the applications that wait for it. */
@Component
class BuildingWorker {
    private static final String BUILDINGS_UNAVAILABLE = "BUILDINGS_UNAVAILABLE";

    private final ExternalTaskQueue queue;
    private final BuildingRegistry registry;
    private final BuildingChecks checks;
    private final TransactionTemplate transaction;

    BuildingWorker(
            ExternalTaskService tasks,
            BuildingRegistry registry,
            BuildingChecks checks,
            TransactionTemplate transaction) {
        this.queue = new ExternalTaskQueue(tasks, "building-check", registry.longestWait());
        this.registry = registry;
        this.checks = checks;
        this.transaction = transaction;
    }

    @Scheduled(fixedDelayString = "${grants.buildings.poll}")
    void work() {
        queue.forEach(this::check);
    }

    private void check(ExternalTaskQueue.Waiting application) {
        Check check = checks.begin(application.applicationId());
        BuildingReply reply = registry.ask(check.buildingIdentifier(), check.id());
        transaction.executeWithoutResult(status -> {
            checks.finish(check, reply);
            goOn(application, reply);
        });
    }

    private static void goOn(ExternalTaskQueue.Waiting application, BuildingReply reply) {
        switch (reply) {
            case BuildingReply.Found found ->
                application.goOn(
                        switch (found.status()) {
                            case ACTIVE -> Vars.buildingAnswer(BuildingOutcome.FOUND, found.floors());
                            // The number described a building that is another one now.
                            case CANCELLED -> Vars.buildingAnswer(BuildingOutcome.CANCELLED, null);
                        });
            case BuildingReply.NotFound notFound ->
                application.goOn(Vars.buildingAnswer(BuildingOutcome.NOT_FOUND, null));
            case BuildingReply.Unavailable unavailable -> application.goOnWithError(BUILDINGS_UNAVAILABLE);
        }
    }
}
