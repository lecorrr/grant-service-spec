package lab.grants.process;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.operaton.bpm.engine.ExternalTaskService;
import org.operaton.bpm.engine.OptimisticLockingException;
import org.operaton.bpm.engine.externaltask.LockedExternalTask;
import org.operaton.bpm.engine.variable.VariableMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;

/**
 * The applications that wait at one step for somebody outside. A task belongs to this worker while it is locked. If the
 * service dies with a question on the way, the lock runs out and the question is asked again.
 */
final class ExternalTaskQueue {
    private static final Logger LOG = LoggerFactory.getLogger(ExternalTaskQueue.class);
    /** For what is written to the database before and after the question. */
    private static final Duration RESERVE = Duration.ofSeconds(10);

    private static final int ATTEMPTS = 3;
    private static final Duration BETWEEN_ATTEMPTS = Duration.ofMinutes(1);

    private final String worker = "worker-" + UUID.randomUUID();
    private final ExternalTaskService tasks;
    private final String topic;
    private final Duration lock;
    private final ApplicationAvailability service;

    /** @param longestWait for the answer from outside */
    ExternalTaskQueue(ExternalTaskService tasks, String topic, Duration longestWait, ApplicationAvailability service) {
        this.tasks = tasks;
        this.topic = topic;
        this.lock = longestWait.plus(RESERVE);
        this.service = service;
    }

    /** One application at this step. */
    final class Waiting {
        private final LockedExternalTask task;

        private Waiting(LockedExternalTask task) {
            this.task = task;
        }

        UUID applicationId() {
            return UUID.fromString((String) task.getVariables().get(Vars.APPLICATION_ID));
        }

        void goOn() {
            tasks.complete(task.getId(), worker);
        }

        void goOn(VariableMap answer) {
            tasks.complete(task.getId(), worker, answer);
        }

        /** The error leads to the pause that the process has drawn for it. */
        void goOnWithError(String code) {
            tasks.handleBpmnError(task.getId(), worker, code);
        }
    }

    /**
     * One after the other, until nobody waits. Before the service is ready, it still moves applications to the newest
     * model, and what comes after the answer knows no other. When it stops, the next start takes the rest.
     */
    void forEach(Consumer<Waiting> work) {
        while (service.getReadinessState() == ReadinessState.ACCEPTING_TRAFFIC) {
            List<LockedExternalTask> next = fetch();
            if (next.isEmpty()) {
                return;
            }
            next.forEach(task -> attempt(work, task));
        }
    }

    private List<LockedExternalTask> fetch() {
        return tasks.fetchAndLock(1, worker)
                .topic(topic, lock.toMillis())
                .variables(Vars.APPLICATION_ID)
                .execute();
    }

    private void attempt(Consumer<Waiting> work, LockedExternalTask task) {
        try {
            work.accept(new Waiting(task));
        } catch (RuntimeException e) {
            if (waitsNoMore(task)) {
                LOG.info(
                        "The answer for the step {} of {} came too late: {}",
                        topic,
                        task.getBusinessKey(),
                        e.toString());
            } else if (e instanceof OptimisticLockingException) {
                // No failure, and no attempt lost. If nobody takes the application further, the lock runs out.
                LOG.info(
                        "The answer for the step {} of {} met another change: {}",
                        topic,
                        task.getBusinessKey(),
                        e.toString());
            } else {
                giveBack(task, e);
            }
        }
    }

    /** A timer or the applicant was faster. Then the answer has no place to go to, and nothing has failed. */
    private boolean waitsNoMore(LockedExternalTask task) {
        return tasks.createExternalTaskQuery().externalTaskId(task.getId()).count() == 0;
    }

    /** One application that breaks the worker must not stop the others. After the last attempt it waits for a new start. */
    private void giveBack(LockedExternalTask task, RuntimeException e) {
        int left = (task.getRetries() == null ? ATTEMPTS : task.getRetries()) - 1;
        LOG.error("The step {} of {} failed, attempts left: {}", topic, task.getBusinessKey(), left, e);
        tasks.handleFailure(task.getId(), worker, e.getClass().getSimpleName(), left, BETWEEN_ATTEMPTS.toMillis());
    }
}
