package lab.grants.cases;

import java.time.LocalDate;
import lab.grants.rules.Deadlines;
import org.springframework.stereotype.Component;

@Component
public class Terms {
    private final CalendarStore calendar;
    private final ReviewStore reviews;

    Terms(CalendarStore calendar, ReviewStore reviews) {
        this.calendar = calendar;
        this.reviews = reviews;
    }

    /** With the calendar of this moment: somebody may have written down a day off a minute ago. */
    public Deadlines deadlines() {
        return new Deadlines(calendar.read());
    }

    /**
     * Always counted from what has happened to the application. A term that was moved before is no place to count from:
     * every rule that moves it once more would add to the others. But it never goes back behind the day that the
     * applicant has been told.
     */
    LocalDate decideBy(Application application) {
        long pausedDays = reviews.pauses(application.id()).stream()
                .mapToLong(ReviewStore.Pause::days)
                .sum();
        LocalDate counted =
                deadlines().decision(application.registeredOn(), pausedDays, application.extendedOn() != null);
        return counted.isAfter(application.decideBy()) ? counted : application.decideBy();
    }

    Extension extensionFor(Application application, LocalDate invitedOn) {
        if (application.extendedOn() != null) {
            return Extension.USED;
        }
        return invitedOn.isAfter(deadlines().invitation(application.decideBy()))
                ? Extension.TOO_LATE
                : Extension.GRANTED;
    }
}
