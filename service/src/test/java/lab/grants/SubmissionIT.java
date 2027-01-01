package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

class SubmissionIT extends FullService {
    @Test
    @DisplayName("AC-01.1 A complete application gets its number, its date and the day of the decision")
    void applicationIsRegistered() {
        LocalDate monday = nextMonday();
        JsonNode application = Samples.application(monday);
        String token = client.association(Samples.association().code());

        Client.Answer answer = client.submit(token, application);

        assertThat(answer.status()).isEqualTo(201);
        assertThat(answer.json().path("number").asString()).matches("ДЗ-\\d{4}-\\d{6}");
        assertThat(answer.json().path("status").asString()).isEqualTo("REGISTERED");
        assertThat(answer.json().path("registeredOn").asString()).isEqualTo(monday.toString());
        assertThat(answer.json().path("decideBy").asString())
                .isEqualTo(monday.plusDays(30).toString());
        String location = answer.response().headers().firstValue("Location").orElseThrow();
        assertThat(client.get(location, token).json().path("data")).isEqualTo(application);
    }

    @Test
    @DisplayName("AC-01.2 All mistakes are told at once: where, what and how to correct them")
    void mistakesAreToldAtOnce() {
        ObjectNode application = Samples.application(today().plusDays(1));
        application.withObject("/head").put("lastName", "   ");
        application.withObject("/contact").put("phone", "0671234567").put("email", "head");
        application
                .withObject("/building")
                .put("identifier", "99.0000028.0000001")
                .put("floors", 0)
                .put("lifts", 101);
        application.withObject("/meeting").put("number", "3".repeat(51));
        application.withArray("/equipment").addObject().put("kind", "BATTERY").put("quantity", 1);

        Client.Answer answer = client.submit(client.association("99000028"), application);

        refused(answer, 422, "VALIDATION_FAILED");
        assertThat(answer.json().path("errors").valueStream())
                .extracting(
                        error -> error.path("field").asString(),
                        error -> error.path("code").asString(),
                        error -> error.path("message").asString())
                .containsExactlyInAnyOrder(
                        tuple("head.lastName", "REQUIRED", "Заповніть це поле"),
                        tuple("contact.phone", "FORMAT", "Вкажіть телефон у вигляді +380671234567"),
                        tuple("contact.email", "FORMAT", "Вкажіть адресу пошти, наприклад osbb@example.com"),
                        tuple(
                                "building.identifier",
                                "FORMAT",
                                "Вкажіть усі 32 цифри ідентифікатора, крапки між ними можна лишити"),
                        tuple("building.floors", "RANGE", "Найменше можливе значення: 1"),
                        tuple("building.lifts", "RANGE", "Найбільше можливе значення: 100"),
                        tuple("meeting.number", "LENGTH", "Довжина: від 1 до 50 знаків"),
                        tuple("meeting.heldOn", "RANGE", "Цей день ще не настав"),
                        tuple("equipment[2].name", "REQUIRED", "Заповніть це поле"),
                        tuple("equipment[2].price", "REQUIRED", "Заповніть це поле"));
    }

    @Test
    void emptyListAndPriceOfNothingAreMistakes() {
        ObjectNode withoutEquipment = Samples.application(today());
        withoutEquipment.putArray("equipment");
        ObjectNode free = Samples.application(today());
        ((ObjectNode) free.at("/equipment/0")).put("price", "0.00");
        String token = client.association(Samples.association().code());

        assertThat(texts(client.submit(token, withoutEquipment).json().path("errors"), "code"))
                .containsExactly("REQUIRED");
        assertThat(texts(client.submit(token, free).json().path("errors"), "message"))
                .containsExactly("Вкажіть ціну більшу за нуль, у гривнях з копійками, наприклад 185000.00");
    }

    @ParameterizedTest(name = "AC-01.3 {0}")
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "cut off            | \"meeting\":           |                              | Тіло запиту неможливо прочитати.",
                "words for a number | \"floors\":9          | \"floors\":\"дев'ять\"       | Неправильне або невідоме поле: building.floors",
                "text for a number  | \"floors\":9          | \"floors\":\"9\"             | Неправильне або невідоме поле: building.floors",
                "half a floor       | \"floors\":9          | \"floors\":9.5               | Неправильне або невідоме поле: building.floors",
                "number for a text  | \"3/2026\"            | 3                            | Неправильне або невідоме поле: meeting.number",
                "unknown kind       | \"BATTERY\"           | \"WINDMILL\"                 | Неправильне або невідоме поле: equipment[1].kind",
                "unknown field      | \"lifts\":4           | \"lifts\":4,\"cellars\":1    | Неправильне або невідоме поле: building.cellars",
                "field twice        | \"lifts\":4           | \"lifts\":4,\"lifts\":5      | Тіло запиту неможливо прочитати.",
                "nothing in a list  | \"equipment\":[       | \"equipment\":[null,         | Неправильне або невідоме поле: equipment[0]",
            })
    void unreadableRequestLeavesNothingBehind(String name, String part, String replacement, String detail) {
        String good = Samples.application(today()).toString();
        String bad = good.replace(part, replacement == null ? "" : replacement);
        assertThat(bad).isNotEqualTo(good);
        String token = client.association(Samples.association().code());

        Client.Answer answer = client.send(client.request("/api/v1/applications")
                .header("Authorization", "Bearer " + token)
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .POST(BodyPublishers.ofString(bad)));

        refused(answer, 400, "MALFORMED_REQUEST");
        assertThat(answer.json().path("detail").asString()).isEqualTo(detail);
        assertThat(client.get("/api/v1/applications", token)
                        .json()
                        .path("items")
                        .size())
                .isZero();
    }

    @Test
    @DisplayName("AC-01.3 Without a proper key nothing is accepted, and neither is a request that never ends")
    void keyIsRequiredAndSizeIsLimited() {
        String token = client.association(Samples.association().code());
        String application = Samples.application(today()).toString();
        HttpRequest.Builder withoutKey = client.request("/api/v1/applications")
                .header("Authorization", "Bearer " + token)
                .POST(BodyPublishers.ofString(application));

        Client.Answer missing = client.send(withoutKey);
        refused(missing, 400, "MALFORMED_REQUEST");
        assertThat(missing.json().path("detail").asString()).isEqualTo("Бракує заголовка: Idempotency-Key");
        Client.Answer tooShort = client.submit(token, "short", Samples.application(today()));
        refused(tooShort, 400, "MALFORMED_REQUEST");
        assertThat(tooShort.json().path("detail").asString()).isEqualTo("Неправильне значення: Idempotency-Key");
        refused(
                client.post(
                        "/api/v1/applications/" + UUID.randomUUID() + "/explanations",
                        token,
                        "{\"text\": \"" + "а".repeat(300_000) + "\"}"),
                400,
                "MALFORMED_REQUEST");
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
    void buildingIsTheSameWithDotsAndWithout() {
        String token = client.association(Samples.association().code());
        String key = UUID.randomUUID().toString();
        ObjectNode application = Samples.application(today());

        application.withObject("/building").put("identifier", "99.0000028.0000001 20260115.30.0000.28");
        Client.Answer first = client.submit(token, key, application);
        application.withObject("/building").put("identifier", "99000002800000012026011530000028");
        Client.Answer second = client.submit(token, key, application);

        assertThat(second.json().path("id")).isEqualTo(first.json().path("id"));
        assertThat(client.get("/api/v1/applications/" + first.json().path("id").asString(), token)
                        .json()
                        .path("data"))
                .isEqualTo(application);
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
        LocalDate day = nextMonday();
        clock.forward(Duration.between(clock.instant(), Kyiv.endOf(day).minusSeconds(60)));
        Filed beforeMidnight = file(Samples.association(), Samples.application(day));
        clock.forward(Duration.ofSeconds(61));
        Filed afterMidnight = file(Samples.association(), Samples.application(day));

        assertThat(beforeMidnight.registeredOn()).isEqualTo(day);
        assertThat(beforeMidnight.decideBy()).isEqualTo(day.plusDays(30));
        assertThat(afterMidnight.registeredOn()).isEqualTo(day.plusDays(1));
    }

    @Test
    @DisplayName("AC-07.1 A second application is refused with the number of the first, also after an approval")
    void onlyOneApplicationIsActive() {
        Filed first = awaitingDecision();

        Client.Answer second = client.submit(first.token(), Samples.application(today()));
        refused(second, 409, "ACTIVE_APPLICATION_EXISTS");
        assertThat(second.json().path("detail").asString()).contains(first.number());

        decide(first, Samples.CONFIRM);
        assertThat(status(first)).isEqualTo("APPROVED");
        refused(client.submit(first.token(), Samples.application(today())), 409, "ACTIVE_APPLICATION_EXISTS");
    }

    @Test
    @DisplayName("AC-07.2 After a closed application the association may file a new one")
    void newApplicationAfterClosing() {
        Filed first = inReview();
        review(first, Samples.suspend("CONTACT"));
        forwardTo(today().plusDays(23));
        awaitStatus(first, "CLOSED");

        assertThat(client.submit(first.token(), Samples.application(today())).status())
                .isEqualTo(201);
        assertThat(texts(
                        client.get("/api/v1/applications", first.token()).json().path("items"), "status"))
                .containsExactly("REGISTERED", "CLOSED");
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
