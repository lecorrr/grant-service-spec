package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lab.grants.cases.Decision.Grant;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.Ground;
import lab.grants.cases.ReviewStore.Hearing;
import lab.grants.cases.ReviewStore.Suspension;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What an association may do with its own applications. Those of others do not exist for it. */
@Service
@Retryable(includes = ConcurrencyFailureException.class, delay = 50)
public class ApplicantDesk {
    /** What the applicant sees. The defects and the ground are there while it is the applicant's turn. */
    public record View(
            Application application,
            Submission submission,
            NextStep next,
            List<Defect> defects,
            @Nullable Ground ground,
            @Nullable Decision decision,
            List<Message> messages) {}

    private final ApplicationStore applications;
    private final ReviewStore reviews;
    private final DecisionStore decisions;
    private final Terms terms;
    private final Programme programme;
    private final CaseLog log;
    private final ApplicationProcess process;
    private final InstantSource clock;

    ApplicantDesk(
            ApplicationStore applications,
            ReviewStore reviews,
            DecisionStore decisions,
            Terms terms,
            Programme programme,
            CaseLog log,
            ApplicationProcess process,
            InstantSource clock) {
        this.applications = applications;
        this.reviews = reviews;
        this.decisions = decisions;
        this.terms = terms;
        this.programme = programme;
        this.log = log;
        this.process = process;
        this.clock = clock;
    }

    /** The first request with a key registers an application, every repetition returns the same one. */
    @Transactional
    public Application submit(NewApplication submitted) {
        String association = submitted.associationCode();
        applications.queueSubmissionsOf(association);
        Optional<Application> earlier = applications.bySubmissionKey(association, submitted.submissionKey());
        if (earlier.isPresent()) {
            return sameAs(earlier.get(), submitted.submission());
        }
        LocalDate today = Kyiv.dayOf(clock.instant());
        refuseTooMany(submitted.submission(), today);
        boolean againAfterApproval = programme.againAfterApproval(today);
        applications.activeOf(association, againAfterApproval).ifPresent(number -> {
            throw new CaseException.ActiveApplicationExists(number, againAfterApproval);
        });
        refuseWhatWasPaidFor(association, submitted.submission());
        process.submitted(submitted);
        return applications
                .bySubmissionKey(association, submitted.submissionKey())
                .orElseThrow();
    }

    private Application sameAs(Application earlier, Submission submission) {
        if (!applications.submission(earlier.id(), 1).equals(submission)) {
            throw new CaseException.SubmissionKeyReused(earlier.number());
        }
        return earlier;
    }

    @Transactional
    public Application correct(String associationCode, UUID id, Submission submission) {
        Application application = lockOwn(associationCode, id);
        application.mustBe(ApplicationStatus.SUSPENDED);
        refuseTooMany(submission, application.registeredOn());
        refuseWhatWasPaidFor(associationCode, submission);
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        LocalDate suspendedOn =
                reviews.latestSuspension(id).map(Suspension::suspendedOn).orElseThrow();
        applications.addVersion(id, submission, now);
        LocalDate decideBy = terms.decideBy(application);
        applications.decideBy(id, decideBy);
        applications.move(application, ApplicationStatus.REGISTERED);
        log.add(id, now, Wording.APPLICANT, Wording.History.corrected(suspendedOn, today, decideBy));
        Application corrected = applications.get(id);
        process.corrected(corrected);
        return corrected;
    }

    private void refuseTooMany(Submission submission, LocalDate registeredOn) {
        int most = programme.mostBuildings(registeredOn);
        if (submission.buildings().size() > most) {
            throw new CaseException.TooManyBuildings(most);
        }
    }

    /** Another association may have got the money for it by mistake, so that is for the specialist to find out. */
    private void refuseWhatWasPaidFor(String association, Submission submission) {
        List<Grant> grants = decisions.grantsOf(association);
        if (grants.isEmpty()) {
            return;
        }
        for (Submission.Building building : submission.buildings()) {
            if (building.identifier() == null) {
                throw new CaseException.BuildingNotNamed();
            }
            for (Grant grant : grants) {
                if (building.identifier().equals(grant.building().identifier())) {
                    throw new CaseException.BuildingAlreadyFunded(building.address(), grant.applicationNumber());
                }
            }
        }
    }

    @Transactional
    public void explain(String associationCode, UUID id, String explanation) {
        Application application = lockOwn(associationCode, id);
        application.mustBe(ApplicationStatus.HEARING);
        Instant now = clock.instant();
        reviews.explain(reviews.latestHearing(id).orElseThrow().reviewId(), now, explanation);
        log.add(id, now, Wording.APPLICANT, Wording.History.EXPLAINED);
        process.explained(application);
    }

    /** At any step, and nobody asks why. */
    @Transactional
    public void withdraw(String associationCode, UUID id) {
        Application application = lockOwn(associationCode, id);
        application.mustBeAbleToBecome(ApplicationStatus.WITHDRAWN);
        process.withdrawn(application);
    }

    @Transactional(readOnly = true)
    public List<Application> list(String associationCode) {
        return applications.allOf(associationCode);
    }

    @Transactional(readOnly = true)
    public View view(String associationCode, UUID id) {
        Application application = own(associationCode, applications.find(id));
        Submission submission = applications.submission(id, applications.currentVersion(id));
        Decision decision = decisions.find(id).orElse(null);
        List<Message> messages = log.messages(id);
        return switch (application.status()) {
            case SUSPENDED -> {
                LocalDate correctBy =
                        reviews.latestSuspension(id).map(Suspension::correctBy).orElseThrow();
                yield new View(
                        application,
                        submission,
                        NextStep.of(application, correctBy),
                        defectsOf(reviews.latest(id)),
                        null,
                        decision,
                        messages);
            }
            case HEARING -> {
                LocalDate explainBy =
                        reviews.latestHearing(id).map(Hearing::explainBy).orElseThrow();
                yield new View(
                        application,
                        submission,
                        NextStep.of(application, explainBy),
                        List.of(),
                        groundOf(reviews.latest(id)),
                        decision,
                        messages);
            }
            case REGISTERED, IN_REVIEW, AWAITING_DECISION, APPROVED, REFUSED, CLOSED, WITHDRAWN ->
                new View(application, submission, NextStep.of(application, null), List.of(), null, decision, messages);
        };
    }

    private static List<Defect> defectsOf(Review.Entry review) {
        return review.review() instanceof Review.Suspend suspend ? suspend.defects() : List.of();
    }

    private static @Nullable Ground groundOf(Review.Entry review) {
        return review.review() instanceof Review.Refuse refuse ? refuse.ground() : null;
    }

    private Application lockOwn(String associationCode, UUID id) {
        return own(associationCode, applications.lock(id));
    }

    private static Application own(String associationCode, Optional<Application> found) {
        return found.filter(application -> application.associationCode().equals(associationCode))
                .orElseThrow(CaseException.NotFound::new);
    }
}
