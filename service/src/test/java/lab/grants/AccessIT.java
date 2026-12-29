package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.Reader;
import java.net.http.HttpRequest.BodyPublishers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.yaml.snakeyaml.Yaml;

class AccessIT extends FullService {
    /** One operation of the contract, so that a new one cannot be forgotten here. */
    record Operation(String id, String method, String path, String tag) {
        @Override
        public String toString() {
            return id;
        }
    }

    @SuppressWarnings("unchecked")
    static Stream<Operation> operations() throws IOException {
        try (Reader file = Files.newBufferedReader(Path.of("../analysis/api/openapi.yaml"))) {
            Map<String, Object> contract = new Yaml().load(file);
            Map<String, Map<String, Object>> paths = (Map<String, Map<String, Object>>) contract.get("paths");
            return paths.entrySet().stream()
                    .flatMap(path -> path.getValue().entrySet().stream()
                            .filter(entry -> entry.getValue() instanceof Map<?, ?> operation
                                    && operation.containsKey("operationId"))
                            .map(entry -> {
                                Map<String, Object> operation = (Map<String, Object>) entry.getValue();
                                return new Operation(
                                        (String) operation.get("operationId"),
                                        entry.getKey().toUpperCase(Locale.ROOT),
                                        path.getKey()
                                                .replace(
                                                        "{applicationId}",
                                                        UUID.randomUUID().toString()),
                                        ((List<String>) operation.get("tags")).getFirst());
                            }));
        }
    }

    @ParameterizedTest(name = "AC-N04.1 {0} does not work without signing in")
    @MethodSource("operations")
    void nothingWorksWithoutSigningIn(Operation operation) {
        Client.Answer without =
                client.send(client.request(operation.path()).method(operation.method(), BodyPublishers.ofString("{}")));
        Client.Answer wrong = client.send(client.request(operation.path())
                .header("Authorization", "Bearer 0000000000000000000000000000000000000000000")
                .method(operation.method(), BodyPublishers.ofString("{}")));

        for (Client.Answer answer : List.of(without, wrong)) {
            refused(answer, 401, "UNAUTHENTICATED");
            assertThat(answer.response().headers().firstValue("WWW-Authenticate"))
                    .contains("Bearer");
        }
    }

    @ParameterizedTest(name = "AC-N04.2 {0} works only for its own side")
    @MethodSource("operations")
    void everyOperationHasItsSide(Operation operation) {
        String other = operation.tag().equals("agency")
                ? client.association(Samples.association().code())
                : client.staff("kindrat");

        refused(
                client.send(client.request(operation.path())
                        .header("Authorization", "Bearer " + other)
                        .method(operation.method(), BodyPublishers.ofString("{}"))),
                403,
                "FORBIDDEN");
    }

    @Test
    @DisplayName("AC-N04.2 A specialist cannot decide, and the head cannot review")
    void rolesOfTheAgencyDiffer() {
        Filed inReview = inReview();
        Filed reviewed = awaitingDecision();

        refused(
                client.post(inReview.path() + "/reviews", client.staff("verbytskyi"), Samples.APPROVE),
                403,
                "FORBIDDEN");
        refused(
                client.post(reviewed.path() + "/decisions", client.staff("ilnytskyi"), Samples.CONFIRM),
                403,
                "FORBIDDEN");
    }

    @Test
    void whatIsNotInTheContractIsClosed() {
        String staff = client.staff("kindrat");

        refused(client.get("/api/v1/numbers", staff), 403, "FORBIDDEN");
        refused(client.get("/actuator/env", staff), 403, "FORBIDDEN");
        refused(client.get("/", staff), 403, "FORBIDDEN");
        assertThat(client.send(client.request("/actuator/health").GET()).status())
                .isEqualTo(200);
    }

    @Test
    void standSignsInOnlyWhomItKnows() {
        assertThat(client.send(client.request("/stand/sign-in").POST(BodyPublishers.ofString("{\"staff\": \"root\"}")))
                        .status())
                .isEqualTo(400);
        assertThat(client.send(client.request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": -1}")))
                        .status())
                .isEqualTo(422);
        assertThat(client.send(client.request("/stand/clock").GET()).status()).isEqualTo(401);
    }
}
