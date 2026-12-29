package lab.grants.cases;

import java.io.Serializable;

/**
 * An application on its way to being registered. The key tells a repeated request from a second application. It is
 * serializable because the process engine asks for that, even of a value that it only passes on and never stores.
 */
public record NewApplication(String associationCode, String submissionKey, Submission submission)
        implements Serializable {}
