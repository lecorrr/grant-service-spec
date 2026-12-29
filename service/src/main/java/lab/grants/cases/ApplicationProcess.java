package lab.grants.cases;

import lab.grants.rules.Money;

/**
 * The process of analysis/processes/to-be.bpmn, as the desks see it. Every call belongs to the caller's transaction, and
 * the process has moved on to its next stop when it returns.
 */
public interface ApplicationProcess {
    void submitted(NewApplication application);

    void corrected(Application application, int floors, Money price);

    void reviewed(Application application, Review.Outcome outcome);
}
