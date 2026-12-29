package lab.grants.cases;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What the applicant was told, and the last day to act if they have to. */
public record Message(Instant sentAt, String text, @Nullable LocalDate actBy) {}
