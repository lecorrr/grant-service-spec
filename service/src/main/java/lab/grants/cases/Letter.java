package lab.grants.cases;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The letter that repeats a message to an applicant. */
public record Letter(UUID id, Instant requestedAt, String to, String subject, String text) {
    public enum Outcome {
        ACCEPTED,
        REFUSED,
        GIVEN_UP
    }

    /** How it ended, and what the mail server said if it did not take the letter. */
    public record End(Instant at, Outcome outcome, @Nullable String reason) {}

    /** What a case knows of it. Without an end the letter is still on its way. */
    public record Delivery(UUID id, String to, @Nullable End end) {}
}
