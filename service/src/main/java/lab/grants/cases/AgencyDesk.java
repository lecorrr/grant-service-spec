package lab.grants.cases;

import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the agency's people work with. */
@Service
public class AgencyDesk {
    /** Everything about an application on one page. */
    public record CaseFile(
            Application application,
            Submission submission,
            @Nullable RegistryAnswer registry,
            List<HistoryEvent> history) {}

    private final ApplicationStore applications;
    private final RegistryCheckStore checks;
    private final CaseLog log;

    AgencyDesk(ApplicationStore applications, RegistryCheckStore checks, CaseLog log) {
        this.applications = applications;
        this.checks = checks;
        this.log = log;
    }

    @Transactional(readOnly = true)
    public CaseFile open(UUID id) {
        Application application = applications.find(id).orElseThrow(CaseException.NotFound::new);
        return new CaseFile(
                application,
                applications.submission(id, applications.currentVersion(id)),
                checks.lastAnswer(id).orElse(null),
                log.history(id));
    }
}
