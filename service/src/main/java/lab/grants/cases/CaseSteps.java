package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.UUID;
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
    private final CaseLog log;
    private final InstantSource clock;

    CaseSteps(ApplicationStore applications, NumberStore numbers, CaseLog log, InstantSource clock) {
        this.applications = applications;
        this.numbers = numbers;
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
}
