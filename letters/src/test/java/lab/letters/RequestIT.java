package lab.letters;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.rabbitmq.client.AMQP.BasicProperties;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lab.testkit.LettersContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.node.ObjectNode;

@ExtendWith(OutputCaptureExtension.class)
class RequestIT extends FullService {
    @Test
    void twoRequestsWithOneNumberAreOneLetter() {
        ObjectNode request = request().put("aFieldOfNextYear", "is no mistake");
        ObjectNode next = request();

        ask(request);
        ask(request);
        ask(next);

        awaitReceived(next);
        assertThat(letters(request)).isEqualTo(1);
    }

    /** What the contract allows has to fit into the table, and what is a sign longer must not. */
    @Test
    void limitsOfTheContractAreThoseOfTheTable() {
        ObjectNode fits = request();
        Map<String, ObjectNode> tooLong = new HashMap<>();
        for (String field : List.of("to", "subject", "text")) {
            int longest = LettersContract.schema("LetterRequested")
                    .at("/properties/" + field + "/maxLength")
                    .asInt();
            String end = field.equals("to") ? "@example.com" : "";
            fits.put(field, "ї".repeat(longest - end.length()) + end);
            tooLong.put(field, request().put(field, "ї".repeat(longest + 1 - end.length()) + end));
        }

        assertPutAside(tooLong);
        ask(fits);

        awaitReceived(fits);
    }

    @Test
    void nonsenseIsPutAside() {
        Map<String, Consumer<ObjectNode>> nonsense = Map.ofEntries(
                entry("without a time", request -> request.remove("requestedAt")),
                entry("to nobody", request -> request.remove("to")),
                entry("to no address", request -> request.put("to", "osbb.sokil")),
                entry("to two addresses", request -> request.put("to", "a@example.com b@example.com")),
                entry("without a subject", request -> request.put("subject", "")),
                // Whatever stands in the second line would become a header of the letter.
                entry("with a second line", request -> request.put("subject", "Заява\r\nBcc: all@example.com")),
                entry("without a text", request -> request.put("text", "")),
                entry("with a sign that PostgreSQL does not take", request -> request.put("text", "\0")));
        Map<String, ObjectNode> requests = new HashMap<>();
        nonsense.forEach((how, spoil) -> {
            ObjectNode request = request();
            spoil.accept(request);
            requests.put(how, request);
        });

        assertPutAside(requests);
    }

    /** One listener takes them in their order, so after the last one all of them have been looked at. */
    private void assertPutAside(Map<String, ObjectNode> requests) {
        int before = BROKER.messagesIn("letters.dead");
        ObjectNode last = request();

        requests.values().forEach(FullService::ask);
        ask(last);
        awaitReceived(last);

        assertThat(requests)
                .allSatisfy((how, request) -> assertThat(letters(request)).isZero());
        assertThat(BROKER.messagesIn("letters.dead")).isEqualTo(before + requests.size());
    }

    @Test
    void onlySignedRequestsOfTheRightTypeAreRead() {
        String request = request().toString();
        int before = BROKER.messagesIn("letters.dead");

        GRANTS.send(
                "requested",
                new BasicProperties.Builder().type("LetterRequested").build(),
                request);
        GRANTS.send("requested", signed("LetterFinished"), request);
        GRANTS.send("requested", signed("LetterRequested"), "Прошу надіслати листа.");
        GRANTS.send(
                "requested",
                signed("LetterRequested"),
                request().put("letterId", "17").toString());

        await().until(() -> BROKER.messagesIn("letters.dead") == before + 4);
    }

    @Test
    void requestThatCannotBeWrittenDownStaysAtTheBroker(CapturedOutput log) throws SQLException {
        ObjectNode request = request();
        try (Connection superuser = databaseSuperuser();
                Statement statement = superuser.createStatement()) {
            statement.execute("revoke insert on letters from letters_app");
            try {
                ask(request);
                await().until(() -> log.getAll()
                        .lines()
                        .anyMatch(line -> line.contains("An event was not taken")
                                && line.endsWith("permission denied for table letters")));
            } finally {
                statement.execute("grant insert on letters to letters_app");
            }
        }

        awaitReceived(request);
    }
}
