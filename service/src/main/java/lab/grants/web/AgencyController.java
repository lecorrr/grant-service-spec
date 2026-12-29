package lab.grants.web;

import java.time.InstantSource;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lab.grants.access.Caller;
import lab.grants.access.Role;
import lab.grants.api.AgencyApi;
import lab.grants.api.model.CaseFile;
import lab.grants.api.model.DecisionRequest;
import lab.grants.api.model.ReviewRequest;
import lab.grants.api.model.WorkItems;
import lab.grants.cases.AgencyDesk;
import lab.grants.cases.CaseException;
import lab.grants.cases.WorkItem;
import lab.grants.rules.ApplicationStatus;
import lab.grants.rules.Kyiv;
import org.jspecify.annotations.Nullable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AgencyController implements AgencyApi {
    private final AgencyDesk desk;
    private final Caller caller;
    private final InstantSource clock;

    AgencyController(AgencyDesk desk, Caller caller, InstantSource clock) {
        this.desk = desk;
        this.caller = caller;
        this.clock = clock;
    }

    @Override
    public ResponseEntity<WorkItems> listWorkItems(@Nullable String after, Integer limit) {
        Set<ApplicationStatus> statuses = EnumSet.noneOf(ApplicationStatus.class);
        if (caller.is(Role.SPECIALIST)) {
            statuses.add(ApplicationStatus.IN_REVIEW);
        }
        if (caller.is(Role.HEAD)) {
            statuses.add(ApplicationStatus.AWAITING_DECISION);
        }
        AgencyDesk.Queue queue =
                desk.queue(statuses, after == null ? WorkItem.Place.START : PageMark.read(after), limit);
        LocalDate today = Kyiv.dayOf(clock.instant());
        WorkItems items = new WorkItems(queue.items().stream()
                .map(item -> Contract.workItem(item, today))
                .toList());
        return ResponseEntity.ok(queue.next() == null ? items : items.next(PageMark.write(queue.next())));
    }

    @Override
    public ResponseEntity<CaseFile> getCase(UUID applicationId) {
        return ResponseEntity.ok(Contract.caseFile(desk.open(applicationId)));
    }

    @Override
    public ResponseEntity<Void> reviewApplication(UUID applicationId, ReviewRequest request) {
        try {
            desk.review(caller.staff(), applicationId, ReviewRequests.read(request), request.getComment());
        } catch (CaseException.RepeatedDefects e) {
            throw ReviewRequests.repeated(request, e.codes());
        }
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> decide(UUID applicationId, DecisionRequest request) {
        String comment = request.getComment();
        switch (request.getOutcome()) {
            case CONFIRM -> {
                if (comment != null) {
                    throw new InvalidRequest(List.of(
                            FieldErrors.notAllowed("comment", "Зауваження потрібне лише тоді, коли заяву повертають")));
                }
                desk.confirm(caller.staff(), applicationId);
            }
            case RETURN -> {
                if (comment == null) {
                    throw new InvalidRequest(List.of(FieldErrors.required("comment")));
                }
                desk.returnForReview(caller.staff(), applicationId, comment);
            }
        }
        return ResponseEntity.noContent().build();
    }
}
