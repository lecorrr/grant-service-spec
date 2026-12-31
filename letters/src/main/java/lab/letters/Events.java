package lab.letters;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** analysis/integrations/letters.asyncapi.yaml, from the side that sends the letters. */
final class Events {
    static final String EXCHANGE = "letters";
    static final String REQUESTED_QUEUE = "letters.requested";
    /** With the name of the program behind it. */
    static final String FINISHED = "finished.";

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

    record LetterFinished(
            UUID letterId,
            Instant finishedAt,
            Outcome outcome,

            @JsonInclude(JsonInclude.Include.NON_NULL) @Nullable String reason) {}

    enum Outcome {
        ACCEPTED,
        REFUSED,
        GIVEN_UP
    }
}
