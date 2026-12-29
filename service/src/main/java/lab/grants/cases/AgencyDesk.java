package lab.grants.cases;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import lab.grants.rules.ApplicationStatus;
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

    /** A page of a queue, and where the next one starts if there is more. */
    public record Queue(List<WorkItem> items, WorkItem.@Nullable Place next) {}

    private final ApplicationStore applications;
    private final RegistryCheckStore checks;
    private final CaseLog log;

    AgencyDesk(ApplicationStore applications, RegistryCheckStore checks, CaseLog log) {
        this.applications = applications;
        this.checks = checks;
        this.log = log;
    }

    @Transactional(readOnly = true)
    public Queue queue(Set<ApplicationStatus> statuses, WorkItem.Place after, int limit) {
        List<WorkItem> items = applications.queue(statuses, after, limit + 1);
        if (items.size() <= limit) {
            return new Queue(items, null);
        }
        List<WorkItem> page = items.subList(0, limit);
        return new Queue(page, page.getLast().place());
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
