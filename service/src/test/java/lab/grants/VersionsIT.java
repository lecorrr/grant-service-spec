package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpHeaders;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** Two versions of the API, and the applications behind them are the same. All the older tests go through version 1. */
class VersionsIT extends FullService {
    @Test
    @DisplayName("AC-N06.1 A program of version 1 goes the whole way while the agency works in version 2")
    void oldProgramGoesTheWholeWay() {
        Filed filed = inReview();
        String specialist = client.staff("ilnytskyi");

        accepted(client.post(filed.pathInVersion2() + "/reviews", specialist, Samples.suspend("CONTACT")));
        assertThat(texts(card(filed).path("defects"), "code")).containsExactly("CONTACT");

        accepted(client.post(filed.path() + "/corrections", filed.token(), Samples.application(today())));
        awaitStatus(filed, "IN_REVIEW");
        assertThat(client.get(filed.pathInVersion2() + "/case", specialist)
                        .json()
                        .path("amount")
                        .asString())
                .isEqualTo("339500.00");

        accepted(client.post(filed.pathInVersion2() + "/reviews", specialist, Samples.APPROVE));
        accepted(client.post(filed.pathInVersion2() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM));
        JsonNode card = card(filed);
        assertThat(card.path("status").asString()).isEqualTo("APPROVED");
        assertThat(card.path("decision").path("amount").asString()).isEqualTo("339500.00");
    }

    @Test
    @DisplayName("AC-N06.1 An application about one building is the same in both versions, whichever it came by")
    void oneBuildingInBothVersions() {
        ObjectNode older = Samples.application(today());
        ObjectNode newer = Samples.inVersion2(older);
        String token = client.association(Samples.association().code());
        Client.Answer receipt = client.submitInVersion2(token, newer);
        accepted(receipt);
        Filed filed = new Filed(token, receipt.json());

        assertThat(card(filed).path("data")).isEqualTo(older);
        assertThat(client.get(filed.pathInVersion2(), token).json().path("data"))
                .isEqualTo(newer);
    }

    /** The code is for the program, and the text is for the person in front of it. */
    @Test
    @DisplayName("AC-N06.1 A program of version 1 sees a withdrawn application as a closed one")
    void withdrawnIsClosedInVersion1() {
        Filed filed = inReview();
        accepted(client.post(filed.pathInVersion2() + "/withdrawal", filed.token(), ""));

        JsonNode card = card(filed);

        assertThat(card.path("status").asString()).isEqualTo("CLOSED");
        assertThat(card.path("statusText").asString()).isEqualTo("Відкликано");
        assertThat(caseFile(filed).path("status").asString()).isEqualTo("CLOSED");
    }

    @Test
    @DisplayName(
            "AC-N06.2 Every answer of version 1, errors too, says until when it works and where version 2 has the same")
    void everyAnswerOfVersion1SaysWhenItEnds() {
        Filed filed = inReview();
        String application = filed.pathInVersion2();

        assertEnds(client.get(filed.path(), filed.token()), 200, application);
        assertEnds(client.get(filed.path(), "0000"), 401, application);
        assertEnds(client.get(filed.path(), client.staff("verbytskyi")), 403, application);
        assertEnds(client.submit(filed.token(), Samples.application(today())), 409, "/api/v2/applications");
        assertEnds(client.get("/api/v1/work-items?limit=1", client.staff("ilnytskyi")), 200, "/api/v2/work-items");

        assertThat(client.get(application, filed.token()).response().headers().map())
                .doesNotContainKeys("deprecation", "sunset", "link");
    }

    private static void assertEnds(Client.Answer answer, int status, String successor) {
        assertThat(answer.status()).isEqualTo(status);
        HttpHeaders headers = answer.response().headers();
        assertThat(headers.firstValue("Deprecation")).contains("@1803852000");
        assertThat(headers.firstValue("Sunset")).contains("Thu, 30 Sep 2027 21:00:00 GMT");
        assertThat(headers.firstValue("Link")).contains("<" + successor + ">; rel=\"successor-version\"");
    }

    @Test
    @DisplayName("AC-N06.4 The query of the duty page shows who still asks in version 1, and the last day they did")
    void whoStillAsksInVersion1CanBeSeen() {
        Subject association = Samples.association();
        Filed filed = file(association, Samples.application(today()));
        assertThat(lastCall(association.code())).contains(today());

        forwardTo(today().plusDays(3));
        client.get(filed.pathInVersion2(), filed.token());
        assertThat(lastCall(association.code())).contains(today().minusDays(3));
        client.get(filed.path(), filed.token());
        assertThat(lastCall(association.code())).contains(today());

        String modern = Samples.association().code();
        client.get("/api/v2/applications", client.association(modern));
        assertThat(lastCall(modern)).isEmpty();
    }

    private Optional<LocalDate> lastCall(String caller) {
        return db
                .sql(DutyPage.example("Хто ще на старій версії API", "sql").replace(";", ""))
                .query((row, index) ->
                        Map.entry(row.getString("caller"), row.getObject("last_call_on", LocalDate.class)))
                .stream()
                .filter(row -> row.getKey().equals(caller))
                .map(Map.Entry::getValue)
                .findFirst();
    }

    /** The day of the headers, as the contract names it for each operation. */
    @Test
    void contractOfVersion1EndsOnTheSameDay() {
        assertThat(Samples.contract("v1").toString().split("x-sunset=2027-10-01", -1))
                .hasSize(1 + AccessIT.operationsOf("v1").toList().size());
    }
}
