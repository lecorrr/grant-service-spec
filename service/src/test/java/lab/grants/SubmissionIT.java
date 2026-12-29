package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import lab.grants.rules.Kyiv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class SubmissionIT extends FullService {
    @Test
    @DisplayName("AC-01.1 A complete application gets its number, its date and the day of the decision")
    void applicationIsRegistered() {
        JsonNode application = Samples.application(today());
        String token = client.association(Samples.association().code());

        Client.Answer answer = client.submit(token, application);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.json().path("number").asString()).matches("ДЗ-\\d{4}-\\d{6}");
        assertThat(answer.json().path("status").asString()).isEqualTo("REGISTERED");
        assertThat(answer.json().path("registeredOn").asString()).isEqualTo(today().toString());
        assertThat(answer.json().path("decideBy").asString())
                .isEqualTo(today().plusDays(30).toString());
        String location = answer.response().headers().firstValue("Location").orElseThrow();
        assertThat(client.get(location, token).json().path("data")).isEqualTo(application);
    }

    @Test
    @DisplayName("AC-01.4 A repeated request gets the same application")
    void repetitionIsTheSameApplication() {
        String token = client.association(Samples.association().code());
        String key = UUID.randomUUID().toString();
        JsonNode application = Samples.application(today());

        Client.Answer first = client.submit(token, key, application);
        Client.Answer second = client.submit(token, key, application);

        assertThat(second.status()).isEqualTo(201);
        assertThat(second.json().path("id")).isEqualTo(first.json().path("id"));
        assertThat(client.get("/api/v1/applications", token)
                        .json()
                        .path("items")
                        .size())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("AC-01.5 The same key with another content is refused")
    void keyBelongsToOneContent() {
        String token = client.association(Samples.association().code());
        String key = UUID.randomUUID().toString();
        ObjectNode other = Samples.application(today());
        other.withObject("/building").put("floors", 10);
        accepted(client.submit(token, key, Samples.application(today())));

        refused(client.submit(token, key, other), 422, "IDEMPOTENCY_KEY_REUSED");
    }

    @Test
    @DisplayName("AC-02.1 Numbers do not repeat and leave no gaps when many applications come at once")
    void numbersFollowEachOther() throws Exception {
        List<String> tokens = IntStream.range(0, 20)
                .mapToObj(i -> client.association(Samples.association().code()))
                .toList();
        List<Integer> numbers = new ArrayList<>();
        try (ExecutorService threads = Executors.newFixedThreadPool(tokens.size())) {
            List<Future<Client.Answer>> answers = tokens.stream()
                    .map(token -> threads.submit(() -> client.submit(token, Samples.application(today()))))
                    .toList();
            for (Future<Client.Answer> answer : answers) {
                String number = answer.get().json().path("number").asString();
                numbers.add(Integer.parseInt(number.substring("ДЗ-2026-".length())));
            }
        }
        numbers.sort(null);

        assertThat(numbers)
                .isEqualTo(IntStream.range(numbers.getFirst(), numbers.getFirst() + tokens.size())
                        .boxed()
                        .toList());
    }

    @Test
    @DisplayName("AC-02.2 AC-02.3 A minute before midnight in Kyiv is still that day, and the 30 days count from it")
    void dayIsTheOneInKyiv() {
        LocalDate day = today().plusDays(1);
        clock.forward(Duration.between(clock.instant(), Kyiv.endOf(day).minusSeconds(60)));
        Filed beforeMidnight = file(Samples.association(), Samples.application(day));
        clock.forward(Duration.ofSeconds(61));
        Filed afterMidnight = file(Samples.association(), Samples.application(day));

        assertThat(beforeMidnight.registeredOn()).isEqualTo(day);
        assertThat(beforeMidnight.decideBy()).isEqualTo(day.plusDays(30));
        assertThat(afterMidnight.registeredOn()).isEqualTo(day.plusDays(1));
    }

    @Test
    @DisplayName("AC-07.1 A second application is refused with the number of the first")
    void onlyOneApplicationIsActive() {
        Filed first = file(Samples.association(), Samples.application(today()));

        Client.Answer second = client.submit(first.token(), Samples.application(today()));
        refused(second, 409, "ACTIVE_APPLICATION_EXISTS");
        assertThat(second.json().path("detail").asString()).contains(first.number());
    }

    @Test
    @DisplayName("AC-07.3 Of two applications at the same moment one remains")
    void oneOfTwoAtTheSameMoment() throws Exception {
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 5; round++) {
                String token = client.association(Samples.association().code());
                CyclicBarrier together = new CyclicBarrier(2);
                List<Future<Integer>> answers = IntStream.range(0, 2)
                        .mapToObj(i -> threads.submit(() -> {
                            together.await();
                            return client.submit(token, Samples.application(today()))
                                    .status();
                        }))
                        .toList();

                assertThat(List.of(answers.get(0).get(), answers.get(1).get())).containsExactlyInAnyOrder(201, 409);
                assertThat(client.get("/api/v1/applications", token)
                                .json()
                                .path("items")
                                .size())
                        .isEqualTo(1);
            }
        }
    }
}
