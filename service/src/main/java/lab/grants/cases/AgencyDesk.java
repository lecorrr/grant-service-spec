package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lab.grants.cases.Decision.Grant;
import lab.grants.cases.ReviewStore.Hearing;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.resilience.annotation.Retryable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the agency's people do. Every specialist may take every application, but nobody confirms their own review. */
@Service
@Retryable(includes = ConcurrencyFailureException.class, delay = 50)
public class AgencyDesk {
    /**
     * Everything about an application on one page. The buildings are in the order of the submission.
     *
     * @param earlier what this association got before, by other applications
     */
    public record CaseFile(
            Application application,
            NoticeDays noticeDays,
            Submission submission,
            @Nullable RegistryAnswer registry,
            List<BuildingReport> buildings,
            List<Review.Entry> reviews,
            @Nullable String explanation,
            @Nullable Decision decision,
            List<Grant> earlier,
            List<Message> messages,
            List<HistoryEvent> history) {

        /** Of all the buildings, once each of them is counted. */
        public @Nullable Money amount() {
            Money amount = new Money(0);
            for (BuildingReport report : buildings) {
                if (report.calculation() == null) {
                    return null;
                }
                amount = amount.plus(report.calculation().amount());
            }
            return amount;
        }
    }

    /** A page of a queue, and where the next one starts if there is more. */
    public record Queue(List<WorkItem> items, WorkItem.@Nullable Place next) {}

    private final ApplicationStore applications;
    private final RegistryCheckStore checks;
    private final BuildingCheckStore buildingChecks;
    private final WeighingStore weighings;
    private final ReviewStore reviews;
    private final DecisionStore decisions;
    private final Terms terms;
    private final CaseLog log;
    private final ApplicationProcess process;
    private final InstantSource clock;

    AgencyDesk(
            ApplicationStore applications,
            RegistryCheckStore checks,
            BuildingCheckStore buildingChecks,
            WeighingStore weighings,
            ReviewStore reviews,
            DecisionStore decisions,
            Terms terms,
            CaseLog log,
            ApplicationProcess process,
            InstantSource clock) {
        this.applications = applications;
        this.checks = checks;
        this.buildingChecks = buildingChecks;
        this.weighings = weighings;
        this.reviews = reviews;
        this.decisions = decisions;
        this.terms = terms;
        this.log = log;
        this.process = process;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Queue queue(Set<ApplicationStatus> statuses, WorkItem.Place after, int limit) {
        List<WorkItem> items = applications.queue(statuses, after, limit + 1, terms.deadlines());
        if (items.size() <= limit) {
            return new Queue(items, null);
        }
        List<WorkItem> page = items.subList(0, limit);
        return new Queue(page, page.getLast().place());
    }

    @Transactional(readOnly = true)
    public CaseFile open(UUID id) {
        Application application = applications.find(id).orElseThrow(CaseException.NotFound::new);
        int version = applications.currentVersion(id);
        Submission submission = applications.submission(id, version);
        return new CaseFile(
                application,
                NoticeDays.of(application, applications.receivedOn(id), terms.deadlines()),
                submission,
                checks.lastAnswer(id).orElse(null),
                reports(id, version, submission.buildings()),
                reviews.all(id),
                reviews.latestHearing(id).map(Hearing::explanation).orElse(null),
                decisions.find(id).orElse(null),
                decisions.grantsOf(application.associationCode()).stream()
                        .filter(grant -> !grant.applicationNumber().equals(application.number()))
                        .toList(),
                log.messages(id),
                log.history(id));
    }

    /** In the order of the buildings. */
    private List<BuildingReport> reports(UUID id, int version, List<Submission.Building> buildings) {
        Map<Integer, BuildingAnswer> answers = buildingChecks.answers(id, version);
        Map<Integer, List<BuildingFinding>> findings = weighings.findings(id, version);
        Map<Integer, Calculation> calculations = weighings.calculations(id, version);
        List<BuildingReport> reports = new ArrayList<>();
        for (Submission.Building building : buildings) {
            int place = reports.size() + 1;
            String identifier = building.identifier();
            reports.add(new BuildingReport(
                    building,
                    answers.get(place),
                    identifier == null ? List.of() : applications.othersFor(identifier, id),
                    findings.getOrDefault(place, List.of()),
                    calculations.get(place)));
        }
        return reports;
    }

    @Transactional
    public void review(Staff specialist, UUID id, Review proposed, @Nullable String comment) {
        Application application = applications.lock(id).orElseThrow(CaseException.NotFound::new);
        application.mustBe(ApplicationStatus.IN_REVIEW);
        List<Submission.Building> buildings =
                applications.submission(id, applications.currentVersion(id)).buildings();
        Review review = proposed instanceof Review.Suspend suspend
                ? new DefectCheck(buildings, reviews.toldBefore(id)).check(suspend)
                : proposed;
        if (review instanceof Review.Approve) {
            refuseSecondPayment(buildings);
        }
        Instant now = clock.instant();
        boolean heard = review instanceof Review.Refuse refuse
                && reviews.wasHeardAbout(id, refuse.ground().code());
        reviews.add(id, now, specialist, review, comment);
        log.add(id, now, specialist.name(), Wording.History.reviewed(review, buildings), comment);
        process.reviewed(application, review.outcome(), heard);
    }

    @Transactional
    public void confirm(Staff head, UUID id) {
        Application application = awaitingDecisionOf(head, id);
        if (reviews.latest(id).review() instanceof Review.Approve) {
            refuseSecondPayment(
                    applications.submission(id, applications.currentVersion(id)).buildings());
        }
        process.confirmed(application, head);
    }

    @Transactional
    public void returnForReview(Staff head, UUID id, String comment) {
        Application application = awaitingDecisionOf(head, id);
        log.add(id, clock.instant(), head.name(), Wording.History.RETURNED, comment);
        process.returned(application);
    }

    private Application awaitingDecisionOf(Staff head, UUID id) {
        Application application = applications.lock(id).orElseThrow(CaseException.NotFound::new);
        application.mustBe(ApplicationStatus.AWAITING_DECISION);
        if (reviews.wasReviewedBy(id, head.login())) {
            throw new CaseException.ReviewerCannotConfirm(application.number());
        }
        return application;
    }

    /** Of two decisions at the same moment both get past here. Then the table of funded buildings lets only one in. */
    private void refuseSecondPayment(List<Submission.Building> buildings) {
        for (Submission.Building building : buildings) {
            if (building.identifier() != null) {
                decisions.fundedBy(building.identifier()).ifPresent(number -> {
                    throw new CaseException.BuildingAlreadyFunded(building.address(), number);
                });
            }
        }
    }
}
