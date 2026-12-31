package lab.grants.cases;

import java.time.Instant;

/** What the buildings register said about the building of the application as it is now. */
public record BuildingAnswer(Instant answeredAt, BuildingReply.Answer reply) {}
