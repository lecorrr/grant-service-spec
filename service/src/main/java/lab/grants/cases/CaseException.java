package lab.grants.cases;

/** Why a request is turned down. The web layer gives every reason its code and its words. */
public abstract sealed class CaseException extends RuntimeException {
    private static final long serialVersionUID = 1;

    private CaseException(String message) {
        super(message);
    }

    public static final class ActiveApplicationExists extends CaseException {
        private static final long serialVersionUID = 1;
        private final String number;

        ActiveApplicationExists(String number) {
            super(number + " is still active");
            this.number = number;
        }

        public String number() {
            return number;
        }
    }

    /** The key of an earlier application came with another content. */
    public static final class SubmissionKeyReused extends CaseException {
        private static final long serialVersionUID = 1;

        SubmissionKeyReused(String number) {
            super("the key belongs to " + number);
        }
    }
}
