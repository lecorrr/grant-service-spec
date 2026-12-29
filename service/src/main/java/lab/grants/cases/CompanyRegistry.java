package lab.grants.cases;

import java.time.Duration;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The state register of legal entities. */
public interface CompanyRegistry {
    /** Waits for the answer. Must not be called inside a transaction. */
    RegistryReply ask(String associationCode, RequestLog log);

    /** After this long {@link #ask} has returned, whatever happened. */
    Duration longestWait();

    /** Takes note of every message. What it is told is committed before it returns. */
    interface RequestLog {
        /** Before the message goes out. The identifier goes with it. */
        UUID asking(String operation);

        /** After the answer, or after waiting for it. The failure names no person. */
        void finished(UUID messageId, @Nullable String failure);
    }
}
