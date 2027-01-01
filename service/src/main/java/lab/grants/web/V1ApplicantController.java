package lab.grants.web;

import java.util.UUID;
import lab.grants.access.Caller;
import lab.grants.api.v1.ApplicantApi;
import lab.grants.api.v1.model.ApplicationCard;
import lab.grants.api.v1.model.ApplicationData;
import lab.grants.api.v1.model.ApplicationList;
import lab.grants.api.v1.model.Explanation;
import lab.grants.api.v1.model.Receipt;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.Application;
import lab.grants.cases.NewApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** The contract calls every operation of this version deprecated. */
@RestController
@SuppressWarnings("deprecation")
class V1ApplicantController implements ApplicantApi {
    private final ApplicantDesk desk;
    private final Caller caller;

    V1ApplicantController(ApplicantDesk desk, Caller caller) {
        this.desk = desk;
        this.caller = caller;
    }

    @Override
    public ResponseEntity<Receipt> submitApplication(String idempotencyKey, ApplicationData applicationData) {
        Application application = desk.submit(
                new NewApplication(caller.associationCode(), idempotencyKey, V1Contract.submission(applicationData)));
        return ResponseEntity.created(
                        UriComponentsBuilder.fromPath(PATH_GET_APPLICATION).build(application.id()))
                .body(V1Contract.receipt(application));
    }

    @Override
    public ResponseEntity<ApplicationList> listOwnApplications() {
        return ResponseEntity.ok(new ApplicationList(desk.list(caller.associationCode()).stream()
                .map(V1Contract::receipt)
                .toList()));
    }

    @Override
    public ResponseEntity<ApplicationCard> getApplication(UUID applicationId) {
        return ResponseEntity.ok(V1Contract.card(desk.view(caller.associationCode(), applicationId)));
    }

    @Override
    public ResponseEntity<Receipt> correctApplication(UUID applicationId, ApplicationData applicationData) {
        mustHaveOneBuilding(applicationId);
        return ResponseEntity.ok(V1Contract.receipt(
                desk.correct(caller.associationCode(), applicationId, V1Contract.submission(applicationData))));
    }

    @Override
    public ResponseEntity<Void> explain(UUID applicationId, Explanation explanation) {
        mustHaveOneBuilding(applicationId);
        desk.explain(caller.associationCode(), applicationId, explanation.getText());
        return ResponseEntity.noContent().build();
    }

    /** What a program cannot show, its user must not change either. */
    private void mustHaveOneBuilding(UUID applicationId) {
        V1Contract.onlyBuilding(
                desk.view(caller.associationCode(), applicationId).submission());
    }
}
