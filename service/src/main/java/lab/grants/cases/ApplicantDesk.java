package lab.grants.cases;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What an association may do with its own applications. Those of others do not exist for it. */
@Service
public class ApplicantDesk {
    public record View(Application application, Submission submission, NextStep next, List<Message> messages) {}

    private final ApplicationStore applications;
    private final CaseLog log;
    private final ApplicationProcess process;

    ApplicantDesk(ApplicationStore applications, CaseLog log, ApplicationProcess process) {
        this.applications = applications;
        this.log = log;
        this.process = process;
    }

    /** The first request with a key registers an application, every repetition returns the same one. */
    @Transactional
    public Application submit(NewApplication submitted) {
        String association = submitted.associationCode();
        applications.queueSubmissionsOf(association);
        Optional<Application> earlier = applications.bySubmissionKey(association, submitted.submissionKey());
        if (earlier.isPresent()) {
            return sameAs(earlier.get(), submitted.submission());
        }
        applications.activeOf(association).ifPresent(active -> {
            throw new CaseException.ActiveApplicationExists(active.number());
        });
        process.submitted(submitted);
        return applications
                .bySubmissionKey(association, submitted.submissionKey())
                .orElseThrow();
    }

    private Application sameAs(Application earlier, Submission submission) {
        if (!applications.submission(earlier.id(), 1).equals(submission)) {
            throw new CaseException.SubmissionKeyReused(earlier.number());
        }
        return earlier;
    }

    @Transactional(readOnly = true)
    public List<Application> list(String associationCode) {
        return applications.allOf(associationCode);
    }

    @Transactional(readOnly = true)
    public View view(String associationCode, UUID id) {
        Application application = own(associationCode, applications.find(id));
        Submission submission = applications.submission(id, applications.currentVersion(id));
        List<Message> messages = log.messages(id);
        return new View(application, submission, NextStep.of(application), messages);
    }

    private static Application own(String associationCode, Optional<Application> found) {
        return found.filter(application -> application.associationCode().equals(associationCode))
                .orElseThrow(CaseException.NotFound::new);
    }
}
