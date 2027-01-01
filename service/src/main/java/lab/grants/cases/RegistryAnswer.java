package lab.grants.cases;

import java.time.Instant;
import java.util.List;

/** What the register said last, and what the rules made of it. */
public record RegistryAnswer(Instant answeredAt, RegistryReply.Answer reply, List<Finding> findings) {
    public RegistryAnswer {
        findings = List.copyOf(findings);
    }
}
