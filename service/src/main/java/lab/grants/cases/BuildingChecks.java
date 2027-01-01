package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The checks of buildings in the state register. The question is written down before it is asked and the answer after,
 * each in a transaction of its own.
 */
@Service
public class BuildingChecks {
    /** A building that the register has not said anything about yet, and its place in the application. */
    public record Unanswered(int position, String identifier) {}

    /** What to ask about. The identifier of the check goes with the message. */
    public record Check(UUID id, UUID applicationId, int version, Unanswered building) {}

    private final ApplicationStore applications;
    private final BuildingCheckStore checks;
    private final CaseLog log;
    private final InstantSource clock;

    BuildingChecks(ApplicationStore applications, BuildingCheckStore checks, CaseLog log, InstantSource clock) {
        this.applications = applications;
        this.checks = checks;
        this.log = log;
        this.clock = clock;
    }

    @Transactional
    public Check begin(UUID applicationId) {
        int version = applications.currentVersion(applicationId);
        Unanswered next = checks.unanswered(applicationId, version).stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Nothing to ask about: application " + applicationId));
        Check check = new Check(UUID.randomUUID(), applicationId, version, next);
        checks.begin(check, clock.instant());
        return check;
    }

    /** A day of silence is one line in the history, not ninety-six. */
    @Transactional
    public void finish(Check check, BuildingReply reply) {
        Instant now = clock.instant();
        checks.finish(check.id(), now, reply);
        if (reply instanceof BuildingReply.Unavailable && checks.failuresOf(check) == 1) {
            log.add(check.applicationId(), now, Wording.SYSTEM, Wording.History.NO_ANSWER_ABOUT_THE_BUILDING);
        }
    }
}
