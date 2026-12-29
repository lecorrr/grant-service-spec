package lab.grants.web;

import java.util.UUID;
import lab.grants.api.AgencyApi;
import lab.grants.api.model.CaseFile;
import lab.grants.cases.AgencyDesk;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AgencyController implements AgencyApi {
    private final AgencyDesk desk;

    AgencyController(AgencyDesk desk) {
        this.desk = desk;
    }

    @Override
    public ResponseEntity<CaseFile> getCase(UUID applicationId) {
        return ResponseEntity.ok(Contract.caseFile(desk.open(applicationId)));
    }
}
