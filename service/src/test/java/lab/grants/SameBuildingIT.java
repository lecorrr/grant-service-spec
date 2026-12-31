package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/** While one association is being wound up, another one may already have been founded for the same building. */
class SameBuildingIT extends FullService {
    @Test
    @DisplayName("AC-22.1 Both applications are accepted, and each case names the other one")
    void casesNameEachOther() {
        ObjectNode application = Samples.application(today());
        Filed first = file(Samples.association(), application);
        Filed second = file(Samples.association(), application);
        Filed elsewhere = inReview();
        awaitStatus(first, "IN_REVIEW");

        assertThat(othersIn(first)).containsExactly(second.number());
        assertThat(othersIn(second)).containsExactly(first.number());
        assertThat(othersIn(elsewhere)).isEmpty();

        review(first, Samples.suspend("BUILDING"));
        application.set("building", Samples.application(today()).path("building"));
        accepted(client.post(first.path() + "/corrections", first.token(), application));

        assertThat(othersIn(first)).isEmpty();
        assertThat(othersIn(second)).isEmpty();
    }

    @Test
    void applicationWithoutAnIdentifierIsComparedWithNone() {
        ObjectNode application = Samples.application(today());
        application.withObject("/building").remove("identifier");
        file(Samples.association(), application, Samples.building(Samples.application(today())));
        Filed second = file(Samples.association(), application, Samples.building(Samples.application(today())));

        assertThat(othersIn(second)).isEmpty();
    }

    @Test
    @DisplayName("AC-22.2 A building that got its money gets no more, and the second application is refused for it")
    void secondApprovalIsImpossible() {
        JsonNode application = Samples.application(today());
        Filed first = awaitingDecision(application);
        Filed second = awaitingDecision(application);
        Filed third = file(Samples.association(), application);
        awaitStatus(third, "IN_REVIEW");
        decide(first, Samples.CONFIRM);

        Client.Answer review = client.post(third.path() + "/reviews", client.staff("ilnytskyi"), Samples.APPROVE);
        refused(review, 409, "BUILDING_ALREADY_FUNDED");
        assertThat(review.json().path("detail").asString()).contains(first.number());
        refused(
                client.post(second.path() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM),
                409,
                "BUILDING_ALREADY_FUNDED");

        decide(second, Samples.returned("Будинок уже отримав кошти."));
        review(second, Samples.refuse("BUILDING_ALREADY_FUNDED"));
        accepted(client.post(
                second.path() + "/explanations", second.token(), Samples.explanation("Ми про це не знали.")));
        review(second, Samples.refuse("BUILDING_ALREADY_FUNDED"));
        decide(second, Samples.CONFIRM);

        assertThat(status(second)).isEqualTo("REFUSED");
        assertThat(othersIn(first)).containsExactly(third.number());
    }

    /** Both decisions have been let through and stop where they need a number. Only then the way is clear. */
    @Test
    @DisplayName("AC-22.2 Of two decisions at the same moment one gives the money")
    void onePaymentAtTheSameMoment() throws Exception {
        JsonNode application = Samples.application(today());
        List<Filed> rivals = List.of(awaitingDecision(application), awaitingDecision(application));
        String head = client.staff("verbytskyi");

        try (ExecutorService threads = Executors.newFixedThreadPool(2);
                Connection numbers = superuser(database("grants"));
                Statement statement = numbers.createStatement()) {
            numbers.setAutoCommit(false);
            statement.execute("lock table numbers in exclusive mode");
            List<Future<Client.Answer>> answers = rivals.stream()
                    .map(filed -> threads.submit(() -> client.post(filed.path() + "/decisions", head, Samples.CONFIRM)))
                    .toList();
            await().until(() -> waitingForNumbers() == 2);
            numbers.rollback();

            assertThat(answers).extracting(answer -> answer.get().status()).containsExactlyInAnyOrder(204, 409);
        }

        assertThat(rivals).extracting(this::status).containsExactlyInAnyOrder("APPROVED", "AWAITING_DECISION");
    }

    private long waitingForNumbers() {
        return db.sql("select count(*) from pg_locks where relation = 'numbers'::regclass and not granted")
                .query(Long.class)
                .single();
    }

    private List<String> othersIn(Filed filed) {
        return caseFile(filed)
                .path("sameBuilding")
                .valueStream()
                .map(JsonNode::asString)
                .toList();
    }
}
