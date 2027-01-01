package lab.grants.cases;

import java.time.LocalDate;
import java.util.UUID;
import lab.grants.rules.ApplicationStatus;
import org.jspecify.annotations.Nullable;

/** An application without its content. */
public record Application(
        UUID id,
        String number,
        String associationCode,
        ApplicationStatus status,
        LocalDate registeredOn,
        LocalDate decideBy,
        @Nullable LocalDate extendedOn,
        @Nullable LocalDate remindedOn) {

    void mustBe(ApplicationStatus expected) {
        if (status != expected) {
            throw new CaseException.WrongStatus(number, status);
        }
    }

    /** For what is possible in more than one status. */
    void mustBeAbleToBecome(ApplicationStatus next) {
        if (!status.canBecome(next)) {
            throw new CaseException.WrongStatus(number, status);
        }
    }
}
