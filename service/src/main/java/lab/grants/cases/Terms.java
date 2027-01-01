package lab.grants.cases;

import java.time.LocalDate;
import lab.grants.rules.Deadlines;
import org.springframework.stereotype.Component;

/**
 * The day of the decision, always counted from what has happened to the application. A term that was moved before is no
 * place to count from: every rule that moves it once more would add to the others.
 */
@Component
class Terms {
    private final ReviewStore reviews;

    Terms(ReviewStore reviews) {
        this.reviews = reviews;
    }

    LocalDate decideBy(Application application) {
        long pausedDays = reviews.pauses(application.id()).stream()
                .mapToLong(ReviewStore.Pause::days)
                .sum();
        boolean heard = reviews.latestHearing(application.id()).isPresent();
        return Deadlines.decision(application.registeredOn(), pausedDays, heard);
    }
}
