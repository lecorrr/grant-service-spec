package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;
import lab.registers.Building;
import lab.registers.Subject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** An application about several buildings, which is possible since the order of the first of March 2027. */
class SeveralBuildingsIT extends FullService {
    private static final LocalDate NEW_ORDER = LocalDate.of(2027, 3, 1);
    private static final String ADDRESS = "м. Київ, вул. Прикладна, ";

    @BeforeEach
    void newOrderIsInForce() {
        if (today().isBefore(NEW_ORDER)) {
            forwardTo(NEW_ORDER);
        }
    }

    @Test
    @DisplayName("AC-23.1 Up to ten buildings are accepted, if each has an identifier and none is named twice")
    void buildingsAreToldApart() {
        String token = client.association(Samples.association().code());

        ObjectNode unnamed = Samples.application(today(), 3);
        String first = unnamed.at("/buildings/0/identifier").asString();
        unnamed.withObject("/buildings/1").remove("identifier");
        unnamed.withObject("/buildings/2").put("identifier", first.replaceAll("(.{8})(?=.)", "$1."));
        assertThat(errorsOf(client.submitInVersion2(token, unnamed)))
                .containsExactly("buildings[1].identifier REQUIRED", "buildings[2].identifier NOT_ALLOWED");
        assertThat(errorsOf(client.submitInVersion2(token, Samples.application(today(), 11))))
                .containsExactly("buildings LENGTH");

        ObjectNode ten = Samples.application(today(), 10);
        Client.Answer receipt = client.submitInVersion2(token, ten);
        accepted(receipt);
        assertThat(inVersion2(new Filed(token, receipt.json())).path("data")).isEqualTo(ten);
    }

    private static List<String> errorsOf(Client.Answer answer) {
        refused(answer, 422, "VALIDATION_FAILED");
        return answer.json()
                .path("errors")
                .valueStream()
                .map(error -> error.path("field").asString() + " "
                        + error.path("code").asString())
                .toList();
    }

    @Test
    @DisplayName("AC-23.2 AC-23.3 Every building is asked about, compared and counted by itself")
    void everyBuildingByItself() {
        Filed filed = file(known -> known, known -> known.withFloors(4), Building::cancelled);

        JsonNode file = inReview(filed);

        assertThat(file.path("buildings").valueStream())
                .extracting(
                        report -> report.path("address").asString(),
                        report -> texts(report.path("findings"), "code"),
                        report -> report.at("/calculation/floors").asInt(),
                        report -> report.at("/calculation/amount").asString())
                .containsExactly(
                        tuple(ADDRESS + 1, List.of(), 9, "339500.00"),
                        tuple(ADDRESS + 2, List.of("OTHER_FLOORS"), 4, "242500.00"),
                        tuple(ADDRESS + 3, List.of("BUILDING_CANCELLED"), 9, "339500.00"));
        assertThat(file.path("amount").asString()).isEqualTo("921500.00");
        assertThat(textsAbout(ADDRESS, file))
                .containsExactly(
                        ADDRESS + "1. Реєстр будівель відповів, зауважень немає.",
                        ADDRESS + "2. Реєстр будівель відповів. Поверхів у реєстрі будівель інша кількість.",
                        ADDRESS + "3. Реєстр будівель відповів. Ідентифікатор будинку анульовано.");
    }

    /** The register has an impossible number of floors for it, and such an answer is no answer. */
    @Test
    @DisplayName("AC-23.2 One building without an answer does not hold up the others, and a day is for all of them")
    void oneSilentBuilding() {
        Filed filed = file(known -> known.withFloors(0), known -> known, known -> known);
        await().until(() -> askedAbout(filed), List.of("1 UNAVAILABLE")::equals);

        clock.forward(Duration.ofMinutes(15));

        List<String> others = List.of("1 UNAVAILABLE", "2 FOUND", "3 FOUND", "1 UNAVAILABLE");
        await().until(() -> askedAbout(filed), others::equals);
        assertThat(caseInVersion2(filed).has("amount")).isFalse();
        clock.forward(Duration.ofMinutes(23 * 60 + 45));
        JsonNode file = inReview(filed);
        assertThat(file.path("buildings").valueStream())
                .extracting(
                        report -> texts(report.path("findings"), "code"),
                        report -> report.at("/calculation/floorsSource").asString())
                .containsExactly(
                        tuple(List.of("FLOORS_NOT_CONFIRMED"), "APPLICATION"),
                        tuple(List.of(), "REGISTER"),
                        tuple(List.of(), "REGISTER"));
        assertThat(textsAbout("Реєстр будівель не відповів", file)).hasSize(1);
        assertThat(textsAbout(ADDRESS, file))
                .first()
                .isEqualTo(
                        ADDRESS + "1. Реєстр будівель не відповідав добу. Поверхи не підтверджено реєстром будівель.");
    }

    /** One decision is taken on the whole application, so nobody can approve two buildings of three. */
    @Test
    @DisplayName("AC-23.3 AC-09.5 A defect names its building, and the applicant takes that building out")
    void unsuitableBuildingIsTakenOut() {
        Filed filed = file(known -> known, known -> known, Building::cancelled);
        inReview(filed);
        ObjectNode application = (ObjectNode) inVersion2(filed).path("data");
        JsonNode cancelled = ((ArrayNode) application.path("buildings")).remove(2);
        JsonNode review = suspend(cancelled);

        assertThat(errorsOf(reviewInVersion2(filed, Samples.suspend("BUILDING"))))
                .containsExactly("defects[0].building REQUIRED");
        accepted(reviewInVersion2(filed, review));

        JsonNode card = inVersion2(filed);
        assertThat(card.path("defects")).isEqualTo(review.path("defects"));
        assertThat(card.at("/messages/0/text").asString()).contains("1. " + ADDRESS + "3. Що не так: BUILDING Вимога");

        accepted(client.post(filed.pathInVersion2() + "/corrections", filed.token(), application));
        JsonNode file = inReview(filed);

        assertThat(file.path("buildings")).hasSize(2);
        assertThat(file.path("amount").asString()).isEqualTo("679000.00");
        assertThat(file.at("/reviews/0/defects")).isEqualTo(review.path("defects"));
        assertThat(textsAbout("Висновок", file))
                .containsExactly("Висновок: залишити без руху. " + ADDRESS + "3. Що не так: BUILDING");
        accepted(reviewInVersion2(filed, suspend(application.at("/buildings/0"))));
    }

    private static JsonNode suspend(JsonNode building) {
        JsonNode review = Samples.suspend("BUILDING");
        ((ObjectNode) review.at("/defects/0")).set("building", building.path("identifier"));
        return review;
    }

    private Client.Answer reviewInVersion2(Filed filed, Object review) {
        return client.post(filed.pathInVersion2() + "/reviews", client.staff("ilnytskyi"), review.toString());
    }

    @Test
    @DisplayName("AC-23.4 One decision gives money to every building, and the letter says how much each of them gets")
    void moneyForEveryBuilding() {
        Filed filed = approved(file(known -> known, known -> known.withFloors(4)));

        JsonNode card = inVersion2(filed);
        assertThat(card.at("/decision/amount").asString()).isEqualTo("582000.00");
        assertThat(card.at("/decision/buildings").valueStream())
                .extracting(
                        building -> building.path("identifier"),
                        building -> building.path("address").asString(),
                        building -> building.path("amount").asString())
                .containsExactly(
                        tuple(card.at("/data/buildings/0/identifier"), ADDRESS + 1, "339500.00"),
                        tuple(card.at("/data/buildings/1/identifier"), ADDRESS + 2, "242500.00"));
        assertThat(card.at("/messages/0/text").asString().replace('\u00a0', ' '))
                .contains(
                        "погодити кошти, 582 000 грн.\n" + ADDRESS + "1: 339 500 грн.\n" + ADDRESS + "2: 242 500 грн.");
        assertThat(caseInVersion2(filed).path("decision")).isEqualTo(card.path("decision"));
    }

    @Test
    @DisplayName("AC-22.2 AC-23.4 Of two decisions with a building in common one gives money, and the other gives none")
    void onePaymentForTheBuildingInCommon() throws Exception {
        ObjectNode first = Samples.application(today(), 2);
        ObjectNode second = Samples.application(today(), 2);
        ((ArrayNode) second.path("buildings"))
                .set(1, first.withObject("/buildings/0").put("address", ADDRESS + "спільна"));
        List<Filed> rivals = List.of(file(newcomer(), first), file(newcomer(), second));
        for (Filed filed : rivals) {
            inReview(filed);
            accepted(reviewInVersion2(filed, Samples.APPROVE));
        }

        List<Future<Client.Answer>> answers;
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            try (Barrier whileBothGetTheirNumbers = Barrier.at("numbers")) {
                answers = rivals.stream()
                        .map(filed -> threads.submit(() -> decideInVersion2(filed)))
                        .toList();
                whileBothGetTheirNumbers.awaitWaiting(2);
            }
        }

        int winner = answers.getFirst().get().status() == 204 ? 0 : 1;
        Filed loser = rivals.get(1 - winner);
        accepted(answers.get(winner).get());
        assertThat(List.of(answers.get(1 - winner).get(), decideInVersion2(loser)))
                .allSatisfy(answer -> {
                    refused(answer, 409, "BUILDING_ALREADY_FUNDED");
                    assertThat(answer.json().path("detail").asString())
                            .contains(ADDRESS + "спільна", rivals.get(winner).number());
                });
        assertThat(inVersion2(loser).has("decision")).isFalse();
        assertThat(moneyFor(rivals.get(winner))).isEqualTo(2);
        assertThat(moneyFor(loser)).isZero();
    }

    @Test
    @DisplayName("AC-23.5 After an approval come other buildings, and one that was paid for is turned away at once")
    void otherBuildingsAfterAnApproval() {
        Filed first = approved(file(known -> known));
        JsonNode paid = inVersion2(first).at("/data/buildings/0");
        ObjectNode next = Samples.application(today(), 2);
        ObjectNode withThePaidOne = next.deepCopy();
        ((ArrayNode) withThePaidOne.path("buildings")).set(1, paid);

        paidFor(first, client.submitInVersion2(first.token(), withThePaidOne));
        Filed second = file(first.token(), next);
        refused(client.submitInVersion2(first.token(), next), 409, "ACTIVE_APPLICATION_EXISTS");
        inReview(second);
        accepted(reviewInVersion2(second, suspend(next.at("/buildings/1"))));
        paidFor(first, client.post(second.pathInVersion2() + "/corrections", second.token(), withThePaidOne));
        accepted(client.post(second.pathInVersion2() + "/corrections", second.token(), next));

        approved(second);
        JsonNode earlier = caseInVersion2(second).path("earlierGrants");
        assertThat(texts(earlier, "number")).containsExactly(first.number());
        assertThat(earlier.at("/0/building/identifier")).isEqualTo(paid.path("identifier"));
        assertThat(moneyFor(second)).isEqualTo(2);
    }

    private static void paidFor(Filed earlier, Client.Answer answer) {
        refused(answer, 409, "BUILDING_ALREADY_FUNDED");
        assertThat(answer.json().path("detail").asString()).contains(ADDRESS + 1, earlier.number());
    }

    private Filed approved(Filed filed) {
        inReview(filed);
        accepted(reviewInVersion2(filed, Samples.APPROVE));
        accepted(decideInVersion2(filed));
        return filed;
    }

    private Client.Answer decideInVersion2(Filed filed) {
        return client.post(filed.pathInVersion2() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM);
    }

    private int moneyFor(Filed filed) {
        return db.sql("""
                        select count(*) from funded_buildings f join applications a on a.id = f.application_id
                        where a.number = :number""").param("number", filed.number()).query(Integer.class).single();
    }

    @Test
    @DisplayName("AC-N06.3 Version 1 has such an application in its lists and shows no part of it")
    void version1LeadsToVersion2() {
        Filed filed = file(known -> known, known -> known);
        inReview(filed);
        String path = filed.path();
        String applicant = filed.token();
        String specialist = client.staff("ilnytskyi");

        assertThat(texts(client.get("/api/v1/applications", applicant).json().path("items"), "number"))
                .containsExactly(filed.number());
        assertThat(List.of(
                        client.get(path, applicant),
                        client.post(path + "/corrections", applicant, Samples.application(today())),
                        client.post(path + "/explanations", applicant, Samples.explanation("Будинків справді два.")),
                        client.get(path + "/case", specialist),
                        client.post(path + "/reviews", specialist, Samples.APPROVE),
                        client.post(path + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM)))
                .allSatisfy(answer -> {
                    refused(answer, 409, "WRONG_STATUS");
                    assertThat(answer.json().path("detail").asString()).contains("кілька будинків");
                    assertThat(answer.response().headers().firstValue("Link"))
                            .get()
                            .asString()
                            .startsWith("<" + filed.pathInVersion2());
                });
        refused(client.get(path, client.association(Samples.association().code())), 404, "APPLICATION_NOT_FOUND");
    }

    /**
     * For one building more with each of the changes.
     *
     * @param inTheRegister what the register has to say about the building, beside what the application says about it
     */
    @SafeVarargs
    private Filed file(UnaryOperator<Building>... inTheRegister) {
        ObjectNode application = Samples.application(today(), inTheRegister.length);
        IntStream.range(0, inTheRegister.length)
                .mapToObj(i -> inTheRegister[i].apply(Samples.inTheRegister(application.at("/buildings/" + i))))
                .forEach(REGISTERS.buildings()::put);
        return submitted(newcomer(), application);
    }

    private Filed file(String token, ObjectNode application) {
        application.path("buildings").valueStream().map(Samples::inTheRegister).forEach(REGISTERS.buildings()::put);
        return submitted(token, application);
    }

    private String newcomer() {
        Subject association = Samples.association();
        REGISTERS.edr().put(association);
        return client.association(association.code());
    }

    private Filed submitted(String token, ObjectNode application) {
        Client.Answer receipt = client.submitInVersion2(token, application);
        accepted(receipt);
        return new Filed(token, receipt.json());
    }

    private JsonNode inReview(Filed filed) {
        await().until(() -> inVersion2(filed).path("status").asString(), "IN_REVIEW"::equals);
        return caseInVersion2(filed);
    }

    private JsonNode inVersion2(Filed filed) {
        return client.get(filed.pathInVersion2(), filed.token()).json();
    }

    private JsonNode caseInVersion2(Filed filed) {
        return client.get(filed.pathInVersion2() + "/case", client.staff("ilnytskyi"))
                .json();
    }

    /** The place of the building and how the question ended, in the order of asking. */
    private List<String> askedAbout(Filed filed) {
        return db.sql("""
                        select building || ' ' || coalesce(outcome, 'not finished')
                        from building_checks c join applications a on a.id = c.application_id
                        where a.number = :number order by asked_at""").param("number", filed.number()).query(String.class).list();
    }

    private static List<String> textsAbout(String beginning, JsonNode file) {
        return texts(file.path("history"), "text").stream()
                .filter(text -> text.startsWith(beginning))
                .toList();
    }
}
