package lab.letters;

/** What came of an attempt to send a letter. The reasons are the server's own words, if it said any. */
sealed interface Answer {
    record Accepted() implements Answer {}

    /** For good: this letter would always get the same answer. */
    record Refused(String reason) implements Answer {}

    /** This letter does not go now. Others may. */
    record Later(String reason) implements Answer {}

    /** The server takes no letter from us at all. */
    record Away(String reason) implements Answer {}
}
