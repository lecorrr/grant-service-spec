package lab.grants.cases;

import java.time.Instant;
import java.time.InstantSource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lab.grants.cases.Decision.FundedBuilding;
import lab.grants.cases.ReviewStore.Hearing;
import lab.grants.cases.ReviewStore.Suspension;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Deadlines;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** What the process does at its steps. The process begins the transaction, so a step and its effect stay together. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class CaseSteps {
    public record Invitation(LocalDate explainBy, LocalDate decideBy) {}

    /**
     * A building, and how asking the register about it ended.
     *
     * @param registerFloors those that the money may be counted by
     */
    public record Asked(
            Submission.Building building,
            BuildingOutcome outcome,
            @Nullable Integer registerFloors) {}

    private final ApplicationStore applications;
    private final NumberStore numbers;
    private final ReviewStore reviews;
    private final RegistryCheckStore checks;
    private final BuildingCheckStore buildingChecks;
    private final WeighingStore weighings;
    private final DecisionStore decisions;
    private final Terms terms;
    private final CaseLog log;
    private final InstantSource clock;

    CaseSteps(
            ApplicationStore applications,
            NumberStore numbers,
            ReviewStore reviews,
            RegistryCheckStore checks,
            BuildingCheckStore buildingChecks,
            WeighingStore weighings,
            DecisionStore decisions,
            Terms terms,
            CaseLog log,
            InstantSource clock) {
        this.applications = applications;
        this.numbers = numbers;
        this.reviews = reviews;
        this.checks = checks;
        this.buildingChecks = buildingChecks;
        this.weighings = weighings;
        this.decisions = decisions;
        this.terms = terms;
        this.log = log;
        this.clock = clock;
    }

    /** As it is now. Nobody else changes it until the end of the transaction. */
    public Application lock(UUID applicationId) {
        return applications.lock(applicationId).orElseThrow();
    }

    public int countBuildings(UUID applicationId) {
        return submission(applicationId).buildings().size();
    }

    /** How many buildings of the application the register has said nothing about. */
    public int countUnansweredBuildings(UUID applicationId) {
        return buildingChecks
                .unanswered(applicationId, applications.currentVersion(applicationId))
                .size();
    }

    /**
     * What is known about a building when its turn comes.
     *
     * @param place of the building in the application, from one on
     */
    public Asked building(UUID applicationId, int place) {
        int version = applications.currentVersion(applicationId);
        Submission.Building building =
                applications.submission(applicationId, version).buildings().get(place - 1);
        BuildingAnswer answer = buildingChecks.answers(applicationId, version).get(place);
        if (answer == null) {
            BuildingOutcome outcome =
                    building.identifier() == null ? BuildingOutcome.NOT_ASKED : BuildingOutcome.SILENT;
            return new Asked(building, outcome, null);
        }
        return switch (answer.reply()) {
            case BuildingReply.NotFound notFound -> new Asked(building, BuildingOutcome.NOT_FOUND, null);
            case BuildingReply.Found found ->
                switch (found.status()) {
                    case ACTIVE -> new Asked(building, BuildingOutcome.FOUND, found.floors());
                    // The number described a building that is another one now.
                    case CANCELLED -> new Asked(building, BuildingOutcome.CANCELLED, null);
                };
        };
    }

    public Application register(NewApplication submitted) {
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        String number = numbers.next(NumberStore.Kind.APPLICATION, today.getYear());
        LocalDate decideBy = terms.deadlines().decision(today, 0, false);
        UUID id = applications.insert(number, submitted, today, decideBy, now);
        Application registered = applications.get(id);
        log.add(id, now, Wording.APPLICANT, Wording.History.registered(registered));
        log.tell(id, now, Wording.registered(registered));
        return registered;
    }

    public void rememberFindings(UUID applicationId, List<Finding> findings) {
        checks.addFindings(checks.latest(applicationId), findings);
        log.add(applicationId, clock.instant(), Wording.SYSTEM, Wording.History.answered(findings));
    }

    public void rememberBuildingFindings(
            UUID applicationId, int place, BuildingOutcome outcome, List<BuildingFinding> findings) {
        // The day of waiting may end while an answer is being written down. Then the second one waits here.
        lock(applicationId);
        weighings.addFindings(applicationId, applications.currentVersion(applicationId), place, findings);
        List<Submission.Building> buildings = submission(applicationId).buildings();
        String address = buildings.size() == 1 ? null : buildings.get(place - 1).address();
        log.add(
                applicationId,
                clock.instant(),
                Wording.SYSTEM,
                Wording.History.askedAboutBuilding(address, outcome, findings));
    }

    public void rememberCalculation(UUID applicationId, int place, Calculation calculation) {
        weighings.addCalculation(applicationId, applications.currentVersion(applicationId), place, calculation);
    }

    public void reachSpecialist(UUID applicationId) {
        Application application = lock(applicationId);
        boolean silent = application.status() == ApplicationStatus.HEARING
                && reviews.latestHearing(applicationId)
                        .map(Hearing::explanation)
                        .isEmpty();
        if (silent) {
            log.add(applicationId, clock.instant(), Wording.SYSTEM, Wording.History.NOT_EXPLAINED);
        }
        applications.move(application, ApplicationStatus.IN_REVIEW);
    }

    public void reachHead(UUID applicationId) {
        applications.move(lock(applicationId), ApplicationStatus.AWAITING_DECISION);
    }

    /** Returns the last day to correct the application. */
    public LocalDate suspend(UUID applicationId) {
        Application application = lock(applicationId);
        Review.Entry review = reviews.latest(applicationId);
        if (!(review.review() instanceof Review.Suspend suspend)) {
            throw new IllegalStateException(application.number() + " has no defects to tell");
        }
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        Deadlines deadlines = terms.deadlines();
        LocalDate correctBy = deadlines.correction(today);
        reviews.suspend(review.id(), today, correctBy);
        applications.move(application, ApplicationStatus.SUSPENDED);
        log.add(applicationId, now, Wording.SYSTEM, Wording.History.suspended(correctBy));
        LocalDate suspendBy = deadlines.noticeOfDefects(applications.receivedOn(applicationId));
        if (today.isAfter(suspendBy)) {
            log.add(applicationId, now, Wording.SYSTEM, Wording.History.toldLate(suspendBy));
        }
        List<Submission.Building> buildings = submission(applicationId).buildings();
        log.tell(applicationId, now, Wording.defects(application.number(), suspend.defects(), buildings, correctBy));
        return correctBy;
    }

    public void close(UUID applicationId) {
        Application application = lock(applicationId);
        LocalDate correctBy = reviews.latestSuspension(applicationId)
                .map(Suspension::correctBy)
                .orElseThrow();
        Instant now = clock.instant();
        applications.move(application, ApplicationStatus.CLOSED);
        log.add(applicationId, now, Wording.SYSTEM, Wording.History.closed(correctBy));
        log.tell(applicationId, now, Wording.closed(application.number(), correctBy));
    }

    public void withdraw(UUID applicationId) {
        Application application = lock(applicationId);
        Instant now = clock.instant();
        applications.move(application, ApplicationStatus.WITHDRAWN);
        log.add(applicationId, now, Wording.APPLICANT, Wording.History.WITHDRAWN);
        log.tell(applicationId, now, Wording.withdrawn(application.number()));
    }

    public Invitation inviteToExplain(UUID applicationId) {
        Application application = lock(applicationId);
        Review.Entry review = reviews.latest(applicationId);
        if (!(review.review() instanceof Review.Refuse refuse)) {
            throw new IllegalStateException(application.number() + " is not about to be refused");
        }
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        LocalDate explainBy = terms.deadlines().explanation(today);
        reviews.invite(review.id(), explainBy);
        Extension extension = terms.extensionFor(application, today);
        if (extension == Extension.GRANTED) {
            applications.extendedOn(applicationId, today);
        }
        LocalDate decideBy = terms.decideBy(applications.get(applicationId));
        applications.decideBy(applicationId, decideBy);
        applications.move(application, ApplicationStatus.HEARING);
        log.add(applicationId, now, Wording.SYSTEM, Wording.History.invited(explainBy, decideBy, extension));
        log.tell(
                applicationId,
                now,
                Wording.invitation(application.number(), refuse.ground(), explainBy, decideBy, extension));
        return new Invitation(explainBy, decideBy);
    }

    public void decide(UUID applicationId, Staff head) {
        Application application = lock(applicationId);
        Review.Entry review = reviews.latest(applicationId);
        Instant now = clock.instant();
        LocalDate today = Kyiv.dayOf(now);
        Decision decision = switch (review.review()) {
            case Review.Approve approve ->
                new Decision.Approved(
                        numbers.next(NumberStore.Kind.DECISION, today.getYear()), today, countedFor(applicationId));
            case Review.Refuse refuse ->
                new Decision.Refused(numbers.next(NumberStore.Kind.DECISION, today.getYear()), today, refuse.ground());
            case Review.Suspend suspend ->
                throw new IllegalStateException(application.number() + " has nothing to confirm");
        };
        decisions.add(applicationId, decision, review, head);
        if (decision instanceof Decision.Approved approved) {
            fund(applicationId, approved.buildings());
        }
        applications.move(
                application,
                decision instanceof Decision.Approved ? ApplicationStatus.APPROVED : ApplicationStatus.REFUSED);
        log.add(applicationId, now, head.name(), Wording.History.decided(decision));
    }

    /** Of two decisions at the same moment the second one stops here, and nothing of it stays. */
    private void fund(UUID applicationId, List<FundedBuilding> buildings) {
        int version = applications.currentVersion(applicationId);
        int place = 0;
        for (FundedBuilding building : buildings) {
            place++;
            if (!decisions.fund(applicationId, version, place, building)) {
                String before = decisions
                        .fundedBy(Objects.requireNonNull(building.identifier()))
                        .orElseThrow();
                throw new CaseException.BuildingAlreadyFunded(building.address(), before);
            }
        }
    }

    public void announceDecision(UUID applicationId) {
        Application application = applications.get(applicationId);
        Decision decision = decisions.find(applicationId).orElseThrow();
        Instant now = clock.instant();
        log.tell(applicationId, now, Wording.decision(application.number(), decision));
        log.add(applicationId, now, Wording.SYSTEM, Wording.History.TOLD_THE_DECISION);
    }

    public void remind(UUID applicationId) {
        Application application = lock(applicationId);
        Instant now = clock.instant();
        applications.remindedOn(applicationId, Kyiv.dayOf(now));
        log.add(applicationId, now, Wording.SYSTEM, Wording.History.reminded(application.decideBy()));
    }

    private List<FundedBuilding> countedFor(UUID applicationId) {
        Map<Integer, Calculation> calculations =
                weighings.calculations(applicationId, applications.currentVersion(applicationId));
        List<FundedBuilding> counted = new ArrayList<>();
        for (Submission.Building building : submission(applicationId).buildings()) {
            Calculation calculation = Objects.requireNonNull(calculations.get(counted.size() + 1));
            counted.add(new FundedBuilding(building.identifier(), building.address(), calculation.amount()));
        }
        return counted;
    }

    /** What the applicant has sent last. */
    private Submission submission(UUID applicationId) {
        return applications.submission(applicationId, applications.currentVersion(applicationId));
    }
}
