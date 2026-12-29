package lab.registers;

/** What the register does with the next request. */
public enum Mode {
    /** Answers. */
    UP,
    /** Trembita says that the register behind it does not answer. */
    FAULT,
    /** Takes the request and never answers. */
    SILENT,
    /** Answers with a web page, as a proxy in between would. */
    GARBAGE,
    /** Answers, but to somebody else's request. */
    FOREIGN
}
