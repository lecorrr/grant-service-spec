package lab.grants.letters;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import lab.grants.cases.Letter;
import org.jspecify.annotations.Nullable;

/** The two sides of analysis/integrations/letters.asyncapi.yaml, as far as this service needs them. */
final class Events {
    static final String EXCHANGE = "letters";
    static final String REQUESTED = "requested";
    static final String FINISHED_QUEUE = "letters.finished.grants";

    private Events() {}

    record LetterRequested(UUID letterId, Instant requestedAt, String to, String subject, String text) {}

    record LetterFinished(
            UUID letterId,
            Instant finishedAt,
            Letter.Outcome outcome,
            @Nullable String reason) {
        LetterFinished {
            Objects.requireNonNull(letterId);
            Objects.requireNonNull(finishedAt);
            Objects.requireNonNull(outcome);
        }
    }
}
