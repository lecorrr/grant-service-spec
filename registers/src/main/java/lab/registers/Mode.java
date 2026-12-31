package lab.registers;

/** What a register does with the next question. */
public enum Mode {
    /** Answers. */
    UP,
    /** Trembita answers that the register behind it does not. */
    FAULT,
    /** Takes the question and never answers. */
    SILENT,
    /** Answers with a web page, as a proxy in between would. */
    GARBAGE,
    /** Answers, but to somebody else's question. */
    FOREIGN
}
