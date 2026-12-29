package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.util.UUID;
import lab.grants.cases.CompanyRegistry.RequestLog;
import lab.grants.rules.PersonName;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The checks of applications in the state register. The question is written down before it is asked and the answer
 * after, each in a transaction of its own, so nothing is lost when the service stops in between.
 */
@Service
public class RegistryChecks {
    /** What to ask about, and whom to look for in the answer. */
    public record Check(UUID id, UUID applicationId, String associationCode, PersonName head) {}

    private final ApplicationStore applications;
    private final RegistryCheckStore checks;
    private final CaseLog log;
    private final InstantSource clock;
    private final TransactionTemplate transaction;

    RegistryChecks(
            ApplicationStore applications,
            RegistryCheckStore checks,
            CaseLog log,
            InstantSource clock,
            TransactionTemplate transaction) {
        this.applications = applications;
        this.checks = checks;
        this.log = log;
        this.clock = clock;
        this.transaction = transaction;
    }

    @Transactional
    public Check begin(UUID applicationId) {
        int version = applications.currentVersion(applicationId);
        UUID id = checks.begin(applicationId, version, clock.instant());
        return new Check(
                id,
                applicationId,
                applications.get(applicationId).associationCode(),
                applications.submission(applicationId, version).head());
    }

    public RequestLog requestsOf(Check check) {
        return new RequestLog() {
            @Override
            public UUID asking(String operation) {
                UUID messageId = UUID.randomUUID();
                transaction.executeWithoutResult(
                        status -> checks.asking(messageId, check.id(), operation, clock.instant()));
                return messageId;
            }

            @Override
            public void finished(UUID messageId, @Nullable String failure) {
                transaction.executeWithoutResult(status -> checks.asked(messageId, clock.instant(), failure));
            }
        };
    }

    /** Two days of silence are one line in the history, not two hundred. */
    @Transactional
    public void finish(Check check, RegistryReply reply) {
        Instant now = clock.instant();
        checks.finish(check.id(), now, reply);
        if (reply instanceof RegistryReply.Unavailable && checks.wasAnsweredBefore(check.applicationId(), check.id())) {
            log.add(check.applicationId(), now, Wording.SYSTEM, Wording.History.NO_ANSWER);
        }
    }
}
