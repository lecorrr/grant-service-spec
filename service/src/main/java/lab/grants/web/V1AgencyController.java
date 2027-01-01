package lab.grants.web;

import java.time.InstantSource;
import java.time.LocalDate;
import java.util.UUID;
import lab.grants.api.v1.AgencyApi;
import lab.grants.api.v1.model.CaseFile;
import lab.grants.api.v1.model.DecisionRequest;
import lab.grants.api.v1.model.ReviewRequest;
import lab.grants.api.v1.model.WorkItems;
import lab.grants.cases.AgencyDesk;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** The contract calls every operation of this version deprecated. */
@RestController
@SuppressWarnings("deprecation")
class V1AgencyController implements AgencyApi {
    private final AgencyRequests requests;
    private final AgencyDesk desk;
    private final InstantSource clock;

    V1AgencyController(AgencyRequests requests, AgencyDesk desk, InstantSource clock) {
        this.requests = requests;
        this.desk = desk;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<WorkItems> listWorkItems(@Nullable String after, Integer limit) {
        AgencyDesk.Queue queue = requests.queue(after, limit);
        LocalDate today = Kyiv.dayOf(clock.instant());
        WorkItems items = new WorkItems(queue.items().stream()
                .map(item -> V1Contract.workItem(item, today))
                .toList());
        return ResponseEntity.ok(queue.next() == null ? items : items.next(PageMark.write(queue.next())));
    }

    @Override
    public ResponseEntity<CaseFile> getCase(UUID applicationId) {
        return ResponseEntity.ok(V1Contract.caseFile(desk.open(applicationId)));
    }

    @Override
    public ResponseEntity<Void> reviewApplication(UUID applicationId, ReviewRequest request) {
        mustHaveOneBuilding(applicationId);
        requests.review(applicationId, V1Contract.draft(request));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> decide(UUID applicationId, DecisionRequest request) {
        mustHaveOneBuilding(applicationId);
        switch (request.getOutcome()) {
            case CONFIRM -> requests.confirm(applicationId, request.getComment());
            case RETURN -> requests.returnForReview(applicationId, request.getComment());
        }
        return ResponseEntity.noContent().build();
    }

    /** What a program cannot show, its user must not decide either. */
    private void mustHaveOneBuilding(UUID applicationId) {
        V1Contract.onlyBuilding(desk.open(applicationId).submission());
    }
}
