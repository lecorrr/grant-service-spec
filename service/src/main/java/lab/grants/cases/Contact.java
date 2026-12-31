package lab.grants.cases;

import java.time.Instant;
import java.util.UUID;

/** Whether a neighbour answers. */
public sealed interface Contact {
    record Answers(Instant last) implements Contact {}

    /** Nobody has had an answer since then. The number is the one that the neighbour finds in its own log. */
    record Silent(Instant since, UUID request, String error) implements Contact {}

    /** Nobody has asked for a while, or ever. */
    record Unknown() implements Contact {}
}
