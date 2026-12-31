package lab.grants.cases;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What the applicant was told, and the last day to act if they have to. Before version 0.2 there were no letters. */
public record Message(Instant sentAt, String text, @Nullable LocalDate actBy, Letter.@Nullable Delivery letter) {}
