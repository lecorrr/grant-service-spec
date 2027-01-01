package lab.grants.cases;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** The terms of an application that have become longer. A term that has not is absent. */
public record LaterTerms(
        @Nullable LocalDate correctBy,
        @Nullable LocalDate explainBy,
        @Nullable LocalDate decideBy) {
    static final LaterTerms NONE = new LaterTerms(null, null, null);
}
