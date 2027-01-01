package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.List;
import lab.registers.Subject;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** An association with its only application that was not closed, in a service that runs in its own process. */
record Applicant(Client client, String token, String path) {
    static Applicant of(OwnService service, String associationCode) {
        Client client = service.client();
        String token = client.association(associationCode);
        List<JsonNode> own = client.get("/api/v1/applications", token)
                .json()
                .path("items")
                .valueStream()
                .filter(item -> !item.path("status").asString().equals("CLOSED"))
                .toList();
        assertThat(own).hasSize(1);
        return new Applicant(
                client,
                token,
                "/api/v1/applications/" + own.getFirst().path("id").asString());
    }

    /** A new application, for an association and a building that the registers know. */
    static Applicant file(OwnService service, Subject association, ObjectNode application) {
        FullService.REGISTERS.edr().put(association);
        FullService.REGISTERS.buildings().put(Samples.building(application));
        Client client = service.client();
        FullService.accepted(client.submit(client.association(association.code()), application));
        return of(service, association.code());
    }

    JsonNode card() {
        return client.get(path, token).json();
    }

    String status() {
        return card().path("status").asString();
    }

    List<String> messages() {
        return FullService.texts(card().path("messages"), "text");
    }

    JsonNode caseFile() {
        return client.get(path + "/case", client.staff("ilnytskyi")).json();
    }

    JsonNode caseInVersion2() {
        return client.get(pathInVersion2() + "/case", client.staff("ilnytskyi")).json();
    }

    void withdraw() {
        FullService.accepted(client.post(pathInVersion2() + "/withdrawal", token, ""));
    }

    private String pathInVersion2() {
        return path.replace("/v1/", "/v2/");
    }

    void awaitStatus(String status) {
        await().until(this::status, status::equals);
    }

    /** What the applicant sends to one of the addresses of the application. */
    void post(String address, JsonNode body) {
        FullService.accepted(client.post(path + address, token, body));
    }

    void review(Object review) {
        FullService.accepted(client.post(path + "/reviews", client.staff("ilnytskyi"), review.toString()));
    }

    void decide(Object decision) {
        FullService.accepted(client.post(path + "/decisions", client.staff("verbytskyi"), decision.toString()));
    }
}
