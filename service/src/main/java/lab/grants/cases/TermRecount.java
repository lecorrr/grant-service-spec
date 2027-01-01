package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.UUID;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Terms that are running were counted with the calendar of their first day, or by a version that counted in another way.
 * Every start counts them again. It does so before the engine lets its timers go, so nothing ends by the old day.
 *
 * <p>A term only becomes longer: people rely on the day that they were told.
 */
@Component
class TermRecount implements ApplicationRunner {
    private static final Logger LOG = LoggerFactory.getLogger(TermRecount.class);

    private final ApplicationStore applications;
    private final ReviewStore reviews;
    private final Terms terms;
    private final CaseLog log;
    private final ApplicationProcess process;
    private final TransactionTemplate transaction;
    private final InstantSource clock;

    TermRecount(
            ApplicationStore applications,
            ReviewStore reviews,
            Terms terms,
            CaseLog log,
            ApplicationProcess process,
            TransactionTemplate transaction,
            InstantSource clock) {
        this.applications = applications;
        this.reviews = reviews;
        this.terms = terms;
        this.log = log;
        this.process = process;
        this.transaction = transaction;
        this.clock = clock;
    }

    /** What is wrong with one application must not stop the others, and not the service either. */
    @Override
    public void run(ApplicationArguments arguments) {
        int longer = 0;
        for (UUID id : applications.underWay()) {
            try {
                if (transaction.execute(status -> recount(id))) {
                    longer++;
                }
            } catch (RuntimeException e) {
                LOG.error("The terms of application {} are not counted again", id, e);
            }
        }
        LOG.info("The terms of {} applications have become longer", longer);
    }

    private boolean recount(UUID id) {
        Application application = applications.lock(id).orElseThrow();
        LaterTerms later = switch (application.status()) {
            // The term of the decision stands still here, and the correction will have it counted from the beginning.
            case SUSPENDED -> new LaterTerms(laterCorrection(id), null, null);
            case HEARING -> new LaterTerms(null, laterExplanation(id), laterDecision(application));
            case REGISTERED, IN_REVIEW, AWAITING_DECISION -> new LaterTerms(null, null, laterDecision(application));
            case APPROVED, REFUSED, CLOSED, WITHDRAWN -> LaterTerms.NONE;
        };
        if (later.equals(LaterTerms.NONE)) {
            return false;
        }
        process.termsMoved(application, later);
        Instant now = clock.instant();
        log.add(id, now, Wording.SYSTEM, Wording.History.countedAgain(later));
        log.tell(id, now, Wording.countedAgain(application.number(), later));
        return true;
    }

    private @Nullable LocalDate laterCorrection(UUID id) {
        ReviewStore.Suspension suspension = reviews.latestSuspension(id).orElseThrow();
        LocalDate counted = terms.deadlines().correction(suspension.suspendedOn());
        return later(suspension.correctBy(), counted, day -> reviews.correctBy(suspension.reviewId(), day));
    }

    private @Nullable LocalDate laterExplanation(UUID id) {
        ReviewStore.Hearing hearing = reviews.latestHearing(id).orElseThrow();
        LocalDate counted = terms.deadlines().explanation(hearing.invitedOn());
        return later(hearing.explainBy(), counted, day -> reviews.explainBy(hearing.reviewId(), day));
    }

    private @Nullable LocalDate laterDecision(Application application) {
        LocalDate counted = terms.decideBy(application);
        return later(application.decideBy(), counted, day -> applications.decideBy(application.id(), day));
    }

    private static @Nullable LocalDate later(LocalDate told, LocalDate counted, Consumer<LocalDate> remember) {
        if (!counted.isAfter(told)) {
            return null;
        }
        remember.accept(counted);
        return counted;
    }
}
