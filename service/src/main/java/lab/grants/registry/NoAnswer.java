package lab.grants.registry;

/** The register gave nothing to work with. The message says why and quotes no data of a person. */
final class NoAnswer extends Exception {
    private static final long serialVersionUID = 1;

    NoAnswer(String why) {
        super(why);
    }

    String why() {
        return getMessage() == null ? "" : getMessage();
    }
}
