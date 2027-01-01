package lab.grants.cases;

import java.time.LocalDate;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** One line of a queue. The register's name is absent for an association that the register does not know. */
public record WorkItem(Application application, @Nullable String associationName, NoticeDays noticeDays) {

    public boolean isOverdue(LocalDate today) {
        return today.isAfter(application.decideBy());
    }

    Place place() {
        return new Place(application.decideBy(), application.id());
    }

    /** Where a page ended. */
    public record Place(LocalDate decideBy, UUID id) {
        public static final Place START = new Place(LocalDate.of(1, 1, 1), new UUID(0, 0));
    }
}
