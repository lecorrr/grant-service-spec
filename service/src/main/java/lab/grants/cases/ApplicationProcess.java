package lab.grants.cases;

/**
 * The process of analysis/processes/to-be.bpmn, as the desks see it. Every call belongs to the caller's transaction, and
 * the process has moved on to its next stop when it returns.
 *
 * <p>When a timer moves the same application in the same moment, one of the two gives way. Here this is an
 * {@link org.springframework.dao.OptimisticLockingFailureException}: nothing has happened, and the desks try the whole
 * transaction again.
 */
public interface ApplicationProcess {
    void submitted(NewApplication application);

    void corrected(Application application, Submission submission);

    void explained(Application application);

    void withdrawn(Application application);

    /** The process has to know whether the applicant was asked to explain this very ground. */
    void reviewed(Application application, Review.Outcome outcome, boolean applicantHeard);

    void confirmed(Application application, Staff head);

    void returned(Application application);

    /** From now on it waits as long as the applicant has been told. */
    void termsMoved(Application application, LaterTerms later);
}
