package lab.grants.cases;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** What the register said last, and what the rules made of it. */
public record RegistryAnswer(
        Instant answeredAt,
        RegistryReply.Answer reply,
        List<Finding> findings,
        @Nullable Calculation calculation) {
    public RegistryAnswer {
        findings = List.copyOf(findings);
    }
}
