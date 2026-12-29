package lab.grants.web;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lab.grants.api.model.ApplicationCard;
import lab.grants.api.model.ApplicationData;
import lab.grants.api.model.ApplicationStatus;
import lab.grants.api.model.Building;
import lab.grants.api.model.Contact;
import lab.grants.api.model.EquipmentItem;
import lab.grants.api.model.Meeting;
import lab.grants.api.model.Message;
import lab.grants.api.model.NextStep;
import lab.grants.api.model.PersonName;
import lab.grants.api.model.Receipt;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.Application;
import lab.grants.cases.Submission;
import lab.grants.cases.Wording;
import lab.grants.rules.Money;

/** Between the models of the contract and the types of the service. Both have the same names for the same things. */
final class Contract {
    private Contract() {}

    static Submission submission(ApplicationData data) {
        return new Submission(
                new lab.grants.rules.PersonName(
                        data.getHead().getLastName(),
                        data.getHead().getFirstName(),
                        data.getHead().getMiddleName()),
                new Submission.Contact(
                        data.getContact().getEmail(), data.getContact().getPhone()),
                new Submission.Building(
                        data.getBuilding().getAddress(),
                        data.getBuilding().getFloors(),
                        data.getBuilding().getApartments(),
                        data.getBuilding().getLifts()),
                data.getEquipment().stream()
                        .map(item -> new Submission.Equipment(
                                Submission.EquipmentKind.valueOf(item.getKind().name()),
                                item.getName(),
                                item.getQuantity(),
                                Money.parse(item.getPrice())))
                        .toList(),
                new Submission.Meeting(
                        data.getMeeting().getNumber(), data.getMeeting().getHeldOn()));
    }

    static ApplicationData data(Submission submission) {
        lab.grants.rules.PersonName head = submission.head();
        Submission.Building building = submission.building();
        return new ApplicationData(
                new PersonName(head.lastName(), head.firstName()).middleName(head.middleName()),
                new Contact(submission.contact().email(), submission.contact().phone()),
                new Building(building.address(), building.floors(), building.apartments(), building.lifts()),
                submission.equipment().stream()
                        .map(item -> new EquipmentItem(
                                EquipmentItem.KindEnum.valueOf(item.kind().name()),
                                item.name(),
                                item.quantity(),
                                item.price().toString()))
                        .toList(),
                new Meeting(submission.meeting().number(), submission.meeting().heldOn()));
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
        return card;
    }

    private static ApplicationStatus status(Application application) {
        return ApplicationStatus.valueOf(application.status().name());
    }

    private static NextStep next(lab.grants.cases.NextStep next) {
        return new NextStep(NextStep.ActorEnum.valueOf(next.actor().name()), next.text()).by(next.by());
    }

    private static OffsetDateTime at(Instant moment) {
        return moment.atOffset(ZoneOffset.UTC);
    }
}
