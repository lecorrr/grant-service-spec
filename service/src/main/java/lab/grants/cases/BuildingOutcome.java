package lab.grants.cases;

/** How asking about a building ended, in the words of building-findings.dmn. */
public enum BuildingOutcome {
    /** The application has no identifier. */
    NOT_ASKED,
    /** No answer yet, and after a day no answer at all. */
    SILENT,
    NOT_FOUND,
    CANCELLED,
    FOUND
}
