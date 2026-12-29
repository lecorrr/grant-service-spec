package lab.grants.process;

import org.operaton.bpm.engine.ExternalTaskService;
import org.operaton.bpm.engine.ManagementService;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * A mistake of ours stops an application after a few attempts, and Cockpit shows an incident. Every start gives it
 * another attempt, because the version that starts may be the one without the mistake.
 */
@Component
class StoppedApplications implements ApplicationRunner {
    private final ExternalTaskService checks;
    private final ManagementService timers;

    StoppedApplications(ExternalTaskService checks, ManagementService timers) {
        this.checks = checks;
        this.timers = timers;
    }

    @Override
    public void run(ApplicationArguments arguments) {
        checks.createExternalTaskQuery().noRetriesLeft().list().forEach(task -> checks.setRetries(task.getId(), 1));
        timers.createJobQuery().noRetriesLeft().list().forEach(job -> timers.setJobRetries(job.getId(), 1));
    }
}
