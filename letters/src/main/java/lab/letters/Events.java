package lab.letters;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** analysis/integrations/letters.asyncapi.yaml, from the side that sends the letters. */
final class Events {
    static final String REQUESTED_QUEUE = "letters.requested";

    private Events() {}

    /** Its limits are those of the table: what it does not take is not as the contract says. */
    record LetterRequested(UUID letterId, Instant requestedAt, String to, String subject, String text) {
        LetterRequested {
            Objects.requireNonNull(letterId);
            Objects.requireNonNull(requestedAt);
            Objects.requireNonNull(to);
            Objects.requireNonNull(subject);
            Objects.requireNonNull(text);
        }
    }
}
