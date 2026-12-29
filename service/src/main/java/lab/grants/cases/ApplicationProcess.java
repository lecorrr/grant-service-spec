package lab.grants.cases;

import lab.grants.rules.Money;

/**
 * The process of analysis/processes/to-be.bpmn, as the desks see it. Every call belongs to the caller's transaction, and
 * the process has moved on to its next stop when it returns.
 */
public interface ApplicationProcess {
    void submitted(NewApplication application);

    void corrected(Application application, int floors, Money price);

    void explained(Application application);

    /** The process has to know whether the applicant was asked to explain this very ground. */
    void reviewed(Application application, Review.Outcome outcome, boolean applicantHeard);

    void confirmed(Application application, Staff head);

    void returned(Application application);
}
