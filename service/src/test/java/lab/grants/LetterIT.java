package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class LetterIT extends FullService {
    @Test
    @DisplayName("AC-18.3 The case says where each letter goes: to the address that the applicant had given by then")
    void everyMessageHasItsLetter() {
        Filed filed = inReview();
        review(filed, Samples.suspend("CONTACT"));
        ObjectNode corrected = Samples.application(today());
        corrected.withObject("/contact").put("email", "new@osbb.example.com");
        accepted(client.post(filed.path() + "/corrections", filed.token(), corrected));
        awaitStatus(filed, "IN_REVIEW");
        review(filed, Samples.APPROVE);
        decide(filed, Samples.CONFIRM);

        JsonNode messages = caseFile(filed).path("messages");

        assertThat(texts(messages, "text")).isEqualTo(texts(card(filed).path("messages"), "text"));
        List<JsonNode> letters =
                messages.valueStream().map(message -> message.path("letter")).toList();
        assertThat(letters)
                .extracting(letter -> letter.path("to").asString())
                .containsExactly("new@osbb.example.com", "head@osbb.example.com", "head@osbb.example.com");
        assertThat(letters)
                .extracting(letter -> letter.path("status").asString())
                .containsOnly("WAITING");
    }
}
