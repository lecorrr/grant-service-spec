package lab.grants.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lab.grants.api.model.ApplicationCard;
import lab.grants.api.model.ApplicationData;
import lab.grants.api.model.ApplicationStatus;
import lab.grants.api.model.Building;
import lab.grants.api.model.BuildingAnswer;
import lab.grants.api.model.BuildingFinding;
import lab.grants.api.model.BuildingReport;
import lab.grants.api.model.Calculation;
import lab.grants.api.model.CaseFile;
import lab.grants.api.model.Contact;
import lab.grants.api.model.Decision;
import lab.grants.api.model.Defect;
import lab.grants.api.model.EarlierGrant;
import lab.grants.api.model.EquipmentItem;
import lab.grants.api.model.Explanation;
import lab.grants.api.model.FieldError;
import lab.grants.api.model.Finding;
import lab.grants.api.model.FundedBuilding;
import lab.grants.api.model.HistoryEvent;
import lab.grants.api.model.Letter;
import lab.grants.api.model.Meeting;
import lab.grants.api.model.Message;
import lab.grants.api.model.NextStep;
import lab.grants.api.model.PersonName;
import lab.grants.api.model.Receipt;
import lab.grants.api.model.RefusalGround;
import lab.grants.api.model.RegistryAnswer;
import lab.grants.api.model.Review;
import lab.grants.api.model.ReviewOutcome;
import lab.grants.api.model.ReviewRequest;
import lab.grants.api.model.SentMessage;
import lab.grants.api.model.WorkItem;
import lab.grants.cases.AgencyDesk;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.Application;
import lab.grants.cases.BuildingReply;
import lab.grants.cases.RegistryReply;
import lab.grants.cases.Submission;
import lab.grants.cases.Wording;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;

/** Between the models of the contract and the types of the service. Both have the same names for the same things. */
final class Contract {
    private Contract() {}

    static Submission submission(ApplicationData data) {
        List<Submission.Building> buildings =
                data.getBuildings().stream().map(Contract::building).toList();
        if (buildings.size() > 1) {
            mustBeToldApart(buildings);
        }
        return new Submission(
                new lab.grants.rules.PersonName(
                        data.getHead().getLastName(),
                        data.getHead().getFirstName(),
                        data.getHead().getMiddleName()),
                new Submission.Contact(
                        data.getContact().getEmail(), data.getContact().getPhone()),
                buildings,
                new Submission.Meeting(
                        data.getMeeting().getNumber(), data.getMeeting().getHeldOn()));
    }

    private static Submission.Building building(Building building) {
        return new Submission.Building(
                digits(building.getIdentifier()),
                building.getAddress(),
                building.getFloors(),
                building.getApartments(),
                building.getLifts(),
                building.getEquipment().stream()
                        .map(item -> new Submission.Equipment(
                                Submission.EquipmentKind.valueOf(item.getKind().name()),
                                item.getName(),
                                item.getQuantity(),
                                Money.parse(item.getPrice())))
                        .toList());
    }

    /** By their identifiers. The contract can say that only in words. */
    private static void mustBeToldApart(List<Submission.Building> buildings) {
        List<FieldError> errors = new ArrayList<>();
        Set<String> named = new HashSet<>();
        for (int i = 0; i < buildings.size(); i++) {
            String field = "buildings[%d].identifier".formatted(i);
            String identifier = buildings.get(i).identifier();
            if (identifier == null) {
                errors.add(FieldErrors.required(field));
            } else if (!named.add(identifier)) {
                errors.add(FieldErrors.notAllowed(field, "Цей будинок уже є в заяві"));
            }
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequest(errors);
        }
    }

    static ApplicationData data(Submission submission) {
        lab.grants.rules.PersonName head = submission.head();
        return new ApplicationData(
                new PersonName(head.lastName(), head.firstName()).middleName(head.middleName()),
                new Contact(submission.contact().email(), submission.contact().phone()),
                submission.buildings().stream().map(Contract::building).toList(),
                new Meeting(submission.meeting().number(), submission.meeting().heldOn()));
    }

    private static Building building(Submission.Building building) {
        return new Building(
                        building.address(),
                        building.floors(),
                        building.apartments(),
                        building.lifts(),
                        building.equipment().stream()
                                .map(item -> new EquipmentItem(
                                        EquipmentItem.KindEnum.valueOf(
                                                item.kind().name()),
                                        item.name(),
                                        item.quantity(),
                                        item.price().toString()))
                                .toList())
                .identifier(building.identifier());
    }

    /** People copy an identifier with whatever stands between its parts. */
    private static @Nullable String digits(@Nullable String identifier) {
        return identifier == null ? null : identifier.replaceAll("[. ]", "");
    }

    static Receipt receipt(Application application) {
        return new Receipt(
                application.id(),
                application.number(),
                status(application),
                application.registeredOn(),
                application.decideBy());
    }

    static ApplicationCard card(ApplicantDesk.View view) {
        Application application = view.application();
        ApplicationCard card = new ApplicationCard(
                application.id(),
                application.number(),
                status(application),
                Wording.title(application.status()),
                application.registeredOn(),
                application.decideBy(),
                next(view.next()),
                data(view.submission()),
                view.messages().stream()
                        .map(message -> new Message(at(message.sentAt()), message.text()).actBy(message.actBy()))
                        .toList());
        if (!view.defects().isEmpty()) {
            card.setDefects(defects(view.defects()));
        }
        if (view.ground() != null) {
            card.setRefusalGround(ground(view.ground()));
        }
        if (view.decision() != null) {
            card.setDecision(decision(view.decision()));
        }
        return card;
    }

    static CaseFile caseFile(AgencyDesk.CaseFile file) {
        Application application = file.application();
        CaseFile result = new CaseFile(
                application.id(),
                application.number(),
                application.associationCode(),
                status(application),
                application.registeredOn(),
                application.decideBy(),
                data(file.submission()),
                findings(file.registry()),
                file.buildings().stream().map(Contract::report).toList(),
                file.reviews().stream().map(Contract::review).toList(),
                file.earlier().stream()
                        .map(grant -> new EarlierGrant(grant.applicationNumber(), funded(grant.building())))
                        .toList(),
                file.messages().stream().map(Contract::sentMessage).toList(),
                file.history().stream()
                        .map(event ->
                                new HistoryEvent(at(event.at()), event.actor(), event.what()).comment(event.comment()))
                        .toList());
        result.setSuspendBy(file.noticeDays().suspendBy());
        result.setInviteBy(file.noticeDays().inviteBy());
        if (file.registry() != null) {
            result.setRegistry(registry(file.registry()));
        }
        if (file.amount() != null) {
            result.setAmount(file.amount().toString());
        }
        if (file.explanation() != null) {
            result.setExplanation(new Explanation(file.explanation()));
        }
        if (file.decision() != null) {
            result.setDecision(decision(file.decision()));
        }
        return result;
    }

    private static List<Finding> findings(lab.grants.cases.@Nullable RegistryAnswer answer) {
        return answer == null
                ? List.of()
                : answer.findings().stream()
                        .map(finding -> new Finding(Finding.CodeEnum.valueOf(finding.name()), Wording.finding(finding)))
                        .toList();
    }

    private static BuildingReport report(lab.grants.cases.BuildingReport report) {
        BuildingReport result = new BuildingReport(
                        report.building().address(),
                        report.sameBuilding(),
                        report.findings().stream()
                                .map(finding -> new BuildingFinding(
                                        BuildingFinding.CodeEnum.valueOf(finding.name()), Wording.finding(finding)))
                                .toList())
                .identifier(report.building().identifier());
        if (report.answer() != null) {
            result.setAnswer(answer(report.answer()));
        }
        if (report.calculation() != null) {
            result.setCalculation(calculation(report.calculation()));
        }
        return result;
    }

    private static SentMessage sentMessage(lab.grants.cases.Message message) {
        SentMessage result = new SentMessage(at(message.sentAt()), message.text()).actBy(message.actBy());
        return message.letter() == null ? result : result.letter(letter(message.letter()));
    }

    private static Letter letter(lab.grants.cases.Letter.Delivery letter) {
        lab.grants.cases.Letter.End end = letter.end();
        if (end == null) {
            return new Letter(letter.id(), letter.to(), Letter.StatusEnum.WAITING);
        }
        return new Letter(
                        letter.id(),
                        letter.to(),
                        Letter.StatusEnum.valueOf(end.outcome().name()))
                .finishedAt(at(end.at()))
                .reason(end.reason());
    }

    static WorkItem workItem(lab.grants.cases.WorkItem item, LocalDate today) {
        Application application = item.application();
        return new WorkItem(
                        application.id(),
                        application.number(),
                        application.associationCode(),
                        status(application),
                        application.decideBy(),
                        item.isOverdue(today))
                .associationName(item.associationName())
                .suspendBy(item.noticeDays().suspendBy())
                .inviteBy(item.noticeDays().inviteBy())
                .remindedOn(application.remindedOn());
    }

    static AgencyRequests.Draft draft(ReviewRequest request) {
        RefusalGround ground = request.getRefusalGround();
        return new AgencyRequests.Draft(
                lab.grants.cases.Review.Outcome.valueOf(request.getOutcome().name()),
                Objects.requireNonNullElse(request.getDefects(), List.<Defect>of()).stream()
                        .map(defect -> new lab.grants.cases.Review.Defect(
                                lab.grants.cases.Review.DefectCode.valueOf(
                                        defect.getCode().name()),
                                digits(defect.getBuilding()),
                                defect.getWhat(),
                                defect.getRequirement(),
                                defect.getHowToFix()))
                        .toList(),
                ground == null
                        ? null
                        : new lab.grants.cases.Review.Ground(
                                lab.grants.cases.Review.GroundCode.valueOf(
                                        ground.getCode().name()),
                                ground.getText()),
                request.getComment());
    }

    private static ApplicationStatus status(Application application) {
        return ApplicationStatus.valueOf(application.status().name());
    }

    private static NextStep next(lab.grants.cases.NextStep next) {
        return new NextStep(NextStep.ActorEnum.valueOf(next.actor().name()), next.text()).by(next.by());
    }

    private static Review review(lab.grants.cases.Review.Entry entry) {
        Review review = new Review(
                        at(entry.reviewedAt()),
                        entry.reviewer().name(),
                        ReviewOutcome.valueOf(entry.review().outcome().name()))
                .comment(entry.comment());
        return switch (entry.review()) {
            case lab.grants.cases.Review.Approve approve -> review;
            case lab.grants.cases.Review.Suspend suspend -> review.defects(defects(suspend.defects()));
            case lab.grants.cases.Review.Refuse refuse -> review.refusalGround(ground(refuse.ground()));
        };
    }

    private static List<Defect> defects(List<lab.grants.cases.Review.Defect> defects) {
        return defects.stream()
                .map(defect -> new Defect(
                                Defect.CodeEnum.valueOf(defect.code().name()),
                                defect.what(),
                                defect.requirement(),
                                defect.howToFix())
                        .building(defect.building()))
                .toList();
    }

    private static RefusalGround ground(lab.grants.cases.Review.Ground ground) {
        return new RefusalGround(RefusalGround.CodeEnum.valueOf(ground.code().name()), ground.text());
    }

    private static Decision decision(lab.grants.cases.Decision decision) {
        return switch (decision) {
            case lab.grants.cases.Decision.Approved approved ->
                new Decision(
                                approved.number(),
                                approved.decidedOn(),
                                Decision.OutcomeEnum.APPROVED,
                                Wording.HOW_TO_APPEAL)
                        .amount(approved.amount().toString())
                        .buildings(approved.buildings().stream()
                                .map(Contract::funded)
                                .toList());
            case lab.grants.cases.Decision.Refused refused ->
                new Decision(refused.number(), refused.decidedOn(), Decision.OutcomeEnum.REFUSED, Wording.HOW_TO_APPEAL)
                        .refusalGround(ground(refused.ground()));
        };
    }

    private static FundedBuilding funded(lab.grants.cases.Decision.FundedBuilding building) {
        return new FundedBuilding(building.address(), building.amount().toString()).identifier(building.identifier());
    }

    private static RegistryAnswer registry(lab.grants.cases.RegistryAnswer answer) {
        OffsetDateTime answeredAt = at(answer.answeredAt());
        return switch (answer.reply()) {
            case RegistryReply.Found found ->
                new RegistryAnswer(answeredAt, true)
                        .name(found.name())
                        .state(found.state())
                        .stateText(found.stateText())
                        .legalFormCode(found.legalFormCode())
                        .legalFormName(found.legalFormName())
                        .heads(found.heads().stream()
                                .map(head -> head.lastName() + " " + head.firstMiddleName())
                                .toList());
            case RegistryReply.NotFound notFound -> new RegistryAnswer(answeredAt, false);
        };
    }

    private static BuildingAnswer answer(lab.grants.cases.BuildingAnswer answer) {
        OffsetDateTime answeredAt = at(answer.answeredAt());
        return switch (answer.reply()) {
            case BuildingReply.Found found ->
                new BuildingAnswer(answeredAt, true)
                        .status(BuildingAnswer.StatusEnum.valueOf(found.status().name()))
                        .address(found.address())
                        .floors(found.floors());
            case BuildingReply.NotFound notFound -> new BuildingAnswer(answeredAt, false);
        };
    }

    private static Calculation calculation(lab.grants.cases.Calculation calculation) {
        return new Calculation(
                calculation.edition(),
                calculation.floors().number(),
                Calculation.FloorsSourceEnum.valueOf(
                        calculation.floors().source().name()),
                calculation.price().toString(),
                calculation.sharePercent(),
                calculation.cap().toString(),
                calculation.amount().toString());
    }

    private static OffsetDateTime at(Instant moment) {
        return moment.atOffset(ZoneOffset.UTC);
    }
}
