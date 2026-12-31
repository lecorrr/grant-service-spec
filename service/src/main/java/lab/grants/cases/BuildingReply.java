package lab.grants.cases;

import org.jspecify.annotations.Nullable;

/** What came of asking the state register about a building. */
public sealed interface BuildingReply {
    /** The register has said something. */
    sealed interface Answer extends BuildingReply {}

    /** The floors are those above the ground. They are absent where the community has not entered them. */
    record Found(Status status, String address, @Nullable Integer floors) implements Answer {}

    /** The register answered, and it does not know the identifier. */
    record NotFound() implements Answer {}

    /** No answer, a refusal, or an answer nobody can read. It says nothing about the building. */
    record Unavailable(String why) implements BuildingReply {}

    /** An identifier is cancelled when its building is divided, or merged with another. */
    enum Status {
        ACTIVE,
        CANCELLED
    }
}
