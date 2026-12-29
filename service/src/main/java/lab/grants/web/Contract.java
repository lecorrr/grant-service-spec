package lab.grants.web;

import lab.grants.api.model.ApplicationData;
import lab.grants.api.model.ApplicationStatus;
import lab.grants.api.model.Receipt;
import lab.grants.cases.Application;
import lab.grants.cases.Submission;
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

    static Receipt receipt(Application application) {
        return new Receipt(
                application.id(),
                application.number(),
                status(application),
                application.registeredOn(),
                application.decideBy());
    }

    private static ApplicationStatus status(Application application) {
        return ApplicationStatus.valueOf(application.status().name());
    }
}
