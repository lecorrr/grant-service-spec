package lab.grants.cases;

import java.time.Duration;
import java.util.UUID;

/** The state register of buildings. */
public interface BuildingRegistry {
    /** Waits for the answer. Must not be called inside a transaction. The identifier of the message goes with it. */
    BuildingReply ask(String buildingIdentifier, UUID messageId);

    /** After this long {@link #ask} has returned, whatever happened. */
    Duration longestWait();
}
