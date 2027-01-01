package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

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
                        .path("calculation")
                        .path("amount")
                        .asString())
                .isEqualTo("339500.00");

        accepted(client.post(filed.pathInVersion2() + "/reviews", specialist, Samples.APPROVE));
        accepted(client.post(filed.pathInVersion2() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM));
        JsonNode card = card(filed);
        assertThat(card.path("status").asString()).isEqualTo("APPROVED");
        assertThat(card.path("decision").path("amount").asString()).isEqualTo("339500.00");
    }
}
