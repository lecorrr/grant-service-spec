package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Deadlines;
import lab.grants.rules.Kyiv;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the process does at its steps. The process begins the transaction, so a step and its effect stay together. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class CaseSteps {
    private final ApplicationStore applications;
    private final NumberStore numbers;
    private final RegistryCheckStore checks;
    private final CaseLog log;
    private final InstantSource clock;

    CaseSteps(
            ApplicationStore applications,
            NumberStore numbers,
            RegistryCheckStore checks,
            CaseLog log,
            InstantSource clock) {
        this.applications = applications;
        this.numbers = numbers;
        this.checks = checks;
        this.log = log;
        this.clock = clock;
    }

    public Application register(NewApplication submitted) {
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        String number = numbers.next(NumberStore.Kind.APPLICATION, today.getYear());
        UUID id = applications.insert(number, submitted, today, Deadlines.decision(today), now);
        Application registered = applications.get(id);
        log.add(id, now, Wording.APPLICANT, Wording.History.registered(registered));
        log.tell(id, now, Wording.registered(registered), null);
        return registered;
    }

    public void rememberFindings(UUID applicationId, List<Finding> findings) {
        checks.addFindings(checks.latest(applicationId), findings);
        log.add(applicationId, clock.instant(), Wording.SYSTEM, Wording.History.answered(findings));
    }

    public void rememberCalculation(UUID applicationId, Calculation calculation) {
        checks.addCalculation(checks.latest(applicationId), calculation);
    }

    public void reachSpecialist(UUID applicationId) {
        applications.move(lock(applicationId), ApplicationStatus.IN_REVIEW);
    }

    public void reachHead(UUID applicationId) {
        applications.move(lock(applicationId), ApplicationStatus.AWAITING_DECISION);
    }

    private Application lock(UUID applicationId) {
        return applications.lock(applicationId).orElseThrow();
    }
}
