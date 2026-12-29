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
    private final InstantSource clock;

    CaseSteps(ApplicationStore applications, NumberStore numbers, InstantSource clock) {
        this.applications = applications;
        this.numbers = numbers;
        this.clock = clock;
    }

    public Application register(NewApplication submitted) {
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        String number = numbers.next(NumberStore.Kind.APPLICATION, today.getYear());
        UUID id = applications.insert(number, submitted, today, Deadlines.decision(today), now);
        return applications.get(id);
    }
}
