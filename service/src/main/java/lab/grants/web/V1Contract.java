package lab.grants.web;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import lab.grants.api.v1.model.ApplicationCard;
import lab.grants.api.v1.model.ApplicationData;
import lab.grants.api.v1.model.ApplicationStatus;
import lab.grants.api.v1.model.Building;
import lab.grants.api.v1.model.BuildingAnswer;
import lab.grants.api.v1.model.Calculation;
import lab.grants.api.v1.model.CaseFile;
import lab.grants.api.v1.model.Contact;
import lab.grants.api.v1.model.Decision;
import lab.grants.api.v1.model.Defect;
import lab.grants.api.v1.model.EquipmentItem;
import lab.grants.api.v1.model.Explanation;
import lab.grants.api.v1.model.Finding;
import lab.grants.api.v1.model.HistoryEvent;
import lab.grants.api.v1.model.Letter;
import lab.grants.api.v1.model.Meeting;
import lab.grants.api.v1.model.Message;
import lab.grants.api.v1.model.NextStep;
import lab.grants.api.v1.model.PersonName;
import lab.grants.api.v1.model.Receipt;
import lab.grants.api.v1.model.RefusalGround;
import lab.grants.api.v1.model.RegistryAnswer;
import lab.grants.api.v1.model.Review;
import lab.grants.api.v1.model.ReviewOutcome;
import lab.grants.api.v1.model.ReviewRequest;
import lab.grants.api.v1.model.SentMessage;
import lab.grants.api.v1.model.WorkItem;
import lab.grants.cases.AgencyDesk;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.Application;
import lab.grants.cases.BuildingReply;
import lab.grants.cases.BuildingReport;
import lab.grants.cases.RegistryReply;
import lab.grants.cases.Submission;
import lab.grants.cases.Wording;
import lab.grants.rules.Money;
import org.jspecify.annotations.Nullable;

/** Between the models of the contract and the types of the service. Both have the same names for the same things. */
final class V1Contract {
    /** Version 2 shows this application, and the answer says where. */
    static final class SeveralBuildings extends RuntimeException {
        private static final long serialVersionUID = 1;
    }

    private V1Contract() {}

    static Submission submission(ApplicationData data) {
        return new Submission(
                new lab.grants.rules.PersonName(
                        data.getHead().getLastName(),
                        data.getHead().getFirstName(),
                        data.getHead().getMiddleName()),
                new Submission.Contact(
                        data.getContact().getEmail(), data.getContact().getPhone()),
                List.of(new Submission.Building(
                        digits(data.getBuilding().getIdentifier()),
                        data.getBuilding().getAddress(),
                        data.getBuilding().getFloors(),
                        data.getBuilding().getApartments(),
                        data.getBuilding().getLifts(),
                        data.getEquipment().stream()
                                .map(item -> new Submission.Equipment(
                                        Submission.EquipmentKind.valueOf(
                                                item.getKind().name()),
                                        item.getName(),
                                        item.getQuantity(),
                                        Money.parse(item.getPrice())))
                                .toList())),
                new Submission.Meeting(
                        data.getMeeting().getNumber(), data.getMeeting().getHeldOn()));
    }

    static ApplicationData data(Submission submission) {
        lab.grants.rules.PersonName head = submission.head();
        Submission.Building building = onlyBuilding(submission);
        return new ApplicationData(
                new PersonName(head.lastName(), head.firstName()).middleName(head.middleName()),
                new Contact(submission.contact().email(), submission.contact().phone()),
                new Building(building.address(), building.floors(), building.apartments(), building.lifts())
                        .identifier(building.identifier()),
                building.equipment().stream()
                        .map(item -> new EquipmentItem(
                                EquipmentItem.KindEnum.valueOf(item.kind().name()),
                                item.name(),
                                item.quantity(),
                                item.price().toString()))
                        .toList(),
                new Meeting(submission.meeting().number(), submission.meeting().heldOn()));
    }

    /** This version has room for one building, and a part of an application would pass for the whole of it. */
    static Submission.Building onlyBuilding(Submission submission) {
        if (submission.buildings().size() > 1) {
            throw new SeveralBuildings();
        }
        return submission.buildings().getFirst();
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
                file.buildings().getFirst().sameBuilding(),
                findings(file),
                file.reviews().stream().map(V1Contract::review).toList(),
                file.messages().stream().map(V1Contract::sentMessage).toList(),
                file.history().stream()
                        .map(event ->
                                new HistoryEvent(at(event.at()), event.actor(), event.what()).comment(event.comment()))
                        .toList());
        if (file.registry() != null) {
            result.setRegistry(registry(file.registry()));
        }
        BuildingReport report = file.buildings().getFirst();
        if (report.answer() != null) {
            result.setBuilding(building(report.answer()));
        }
        if (report.calculation() != null) {
            result.setCalculation(calculation(report.calculation()));
        }
        if (file.explanation() != null) {
            result.setExplanation(new Explanation(file.explanation()));
        }
        if (file.decision() != null) {
            result.setDecision(decision(file.decision()));
        }
        return result;
    }

    /** Those about the association come first. */
    private static List<Finding> findings(AgencyDesk.CaseFile file) {
        Stream<Finding> association = file.registry() == null
                ? Stream.of()
                : file.registry().findings().stream()
                        .map(finding ->
                                new Finding(Finding.CodeEnum.valueOf(finding.name()), Wording.finding(finding)));
        Stream<Finding> building = file.buildings().getFirst().findings().stream()
                .map(finding -> new Finding(Finding.CodeEnum.valueOf(finding.name()), Wording.finding(finding)));
        return Stream.concat(association, building).toList();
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
                                null,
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

    /** In version 1 nobody withdraws. An application that was withdrawn in version 2 is a closed one here. */
    private static ApplicationStatus status(Application application) {
        return switch (application.status()) {
            case WITHDRAWN -> ApplicationStatus.CLOSED;
            default -> ApplicationStatus.valueOf(application.status().name());
        };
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
                        defect.howToFix()))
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
                        .amount(approved.amount().toString());
            case lab.grants.cases.Decision.Refused refused ->
                new Decision(refused.number(), refused.decidedOn(), Decision.OutcomeEnum.REFUSED, Wording.HOW_TO_APPEAL)
                        .refusalGround(ground(refused.ground()));
        };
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

    private static BuildingAnswer building(lab.grants.cases.BuildingAnswer answer) {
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
