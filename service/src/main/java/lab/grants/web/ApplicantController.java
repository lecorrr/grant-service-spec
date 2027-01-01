package lab.grants.web;

import java.util.UUID;
import lab.grants.access.Caller;
import lab.grants.api.ApplicantApi;
import lab.grants.api.model.ApplicationCard;
import lab.grants.api.model.ApplicationData;
import lab.grants.api.model.ApplicationList;
import lab.grants.api.model.Explanation;
import lab.grants.api.model.Receipt;
import lab.grants.cases.ApplicantDesk;
import lab.grants.cases.Application;
import lab.grants.cases.NewApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

@RestController
class ApplicantController implements ApplicantApi {
    private final ApplicantDesk desk;
    private final Caller caller;

    ApplicantController(ApplicantDesk desk, Caller caller) {
        this.desk = desk;
        this.caller = caller;
    }

    @Override
    public ResponseEntity<Receipt> submitApplication(String idempotencyKey, ApplicationData applicationData) {
        Application application = desk.submit(
                new NewApplication(caller.associationCode(), idempotencyKey, Contract.submission(applicationData)));
        return ResponseEntity.created(
                        UriComponentsBuilder.fromPath(PATH_GET_APPLICATION).build(application.id()))
                .body(Contract.receipt(application));
    }

    @Override
    public ResponseEntity<ApplicationList> listOwnApplications() {
        return ResponseEntity.ok(new ApplicationList(desk.list(caller.associationCode()).stream()
                .map(Contract::receipt)
                .toList()));
    }

    @Override
    public ResponseEntity<ApplicationCard> getApplication(UUID applicationId) {
        return ResponseEntity.ok(Contract.card(desk.view(caller.associationCode(), applicationId)));
    }

    @Override
    public ResponseEntity<Receipt> correctApplication(UUID applicationId, ApplicationData applicationData) {
        return ResponseEntity.ok(Contract.receipt(
                desk.correct(caller.associationCode(), applicationId, Contract.submission(applicationData))));
    }

    @Override
    public ResponseEntity<Void> explain(UUID applicationId, Explanation explanation) {
        desk.explain(caller.associationCode(), applicationId, explanation.getText());
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> withdrawApplication(UUID applicationId) {
        desk.withdraw(caller.associationCode(), applicationId);
        return ResponseEntity.noContent().build();
    }
}
