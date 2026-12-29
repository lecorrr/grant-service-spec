package lab.grants.cases;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What an association may do. */
@Service
public class ApplicantDesk {
    private final ApplicationStore applications;
    private final ApplicationProcess process;

    ApplicantDesk(ApplicationStore applications, ApplicationProcess process) {
        this.applications = applications;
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
}
