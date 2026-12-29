package lab.grants.cases;

import java.time.Instant;
import org.jspecify.annotations.Nullable;

public record HistoryEvent(
        Instant at, String actor, String what, @Nullable String comment) {}
