package lab.grants;

import java.util.concurrent.atomic.AtomicInteger;
import lab.registers.Subject;

/** Requests as the contract wants them, to be sent as they are or to be spoiled by a test. */
final class Samples {
    static final String HEAD_LAST_NAME = "ГНАТЮК";
    static final String HEAD_FIRST_MIDDLE_NAME = "ЛЕСЯ ОСТАПІВНА";

    private static final AtomicInteger CODES = new AtomicInteger(10_000_000);

    private Samples() {}

    /** An association that no other test knows. */
    static Subject association() {
        String code = Integer.toString(CODES.incrementAndGet());
        return Subject.association(code, "ОСББ «ДІМ " + code + "»", HEAD_LAST_NAME, HEAD_FIRST_MIDDLE_NAME);
    }
}
