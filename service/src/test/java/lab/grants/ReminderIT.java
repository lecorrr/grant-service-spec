package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class ReminderIT extends FullService {
    @Test
    @DisplayName(
            "AC-12.1 AC-12.2 Whoever has the application is reminded five working days before the term, and then it is overdue")
    void reminderComesFiveDaysBefore() {
        nextMonday();
        Filed withSpecialist = inReview();
        Filed withHead = awaitingDecision();

        // The term ends on a Wednesday.
        forwardTo(withSpecialist.decideBy().minusDays(8));
        assertThat(workItem("ilnytskyi", withSpecialist).has("remindedOn")).isFalse();
        forwardTo(withSpecialist.decideBy().minusWeeks(1));

        await().until(() -> workItem("ilnytskyi", withSpecialist).has("remindedOn"));
        await().until(() -> workItem("verbytskyi", withHead).has("remindedOn"));
        assertThat(workItem("ilnytskyi", withSpecialist).path("remindedOn").asString())
                .isEqualTo(today().toString());
        assertThat(texts(caseFile(withSpecialist).path("history"), "text"))
                .last()
                .asString()
                .startsWith("Нагадування про строк");

        forwardTo(withSpecialist.decideBy());
        assertThat(workItem("ilnytskyi", withSpecialist).path("overdue").asBoolean())
                .isFalse();
        forwardTo(withSpecialist.decideBy().plusDays(1));
        assertThat(workItem("ilnytskyi", withSpecialist).path("overdue").asBoolean())
                .isTrue();
    }

    @Test
    @DisplayName("AC-12.1 The head gets a reminder of their own when an application arrives in the last days")
    void nextOneIsRemindedToo() {
        Filed filed = inReview();
        forwardTo(filed.decideBy().minusDays(3));
        await().until(() -> workItem("ilnytskyi", filed).has("remindedOn"));

        review(filed, Samples.APPROVE);

        await().until(() -> workItem("verbytskyi", filed).has("remindedOn"));
        assertThat(texts(caseFile(filed).path("history"), "text"))
                .filteredOn(text -> text.startsWith("Нагадування про строк"))
                .hasSize(2);
    }

    /**
     * The engine reads the timer of the reminder, and the decision has to take it away. Here the engine is stopped in
     * between, at the number of the decision, and somebody else takes the timer first.
     */
    @Test
    @DisplayName("A decision that comes in the same moment as the reminder is taken all the same")
    void decisionMeetsTheReminder() throws SQLException {
        Filed filed = awaitingDecision();
        CompletableFuture<Client.Answer> decision;
        try (Connection other = superuser(database("grants"));
                Statement sql = other.createStatement()) {
            other.setAutoCommit(false);
            sql.execute("lock table numbers in share mode");
            decision = CompletableFuture.supplyAsync(() -> decideAtOnce(filed));
            await().until(ReminderIT::somebodyWaits);
            asSuperuser("""
                    update act_ru_job set rev_ = rev_ + 1
                    where process_instance_id_ in (
                        select proc_inst_id_ from act_ru_execution where business_key_ = '%s')""".formatted(filed.number()));
            other.commit();
        }

        accepted(decision.join());
        assertThat(status(filed)).isEqualTo("APPROVED");
        assertThat(card(filed).path("messages")).hasSize(2);
    }

    private Client.Answer decideAtOnce(Filed filed) {
        return client.post(filed.path() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM);
    }

    private static boolean somebodyWaits() throws SQLException {
        try (Connection superuser = superuser(database("grants"));
                Statement sql = superuser.createStatement();
                ResultSet rows = sql.executeQuery("select 1 from pg_locks where not granted")) {
            return rows.next();
        }
    }

    private JsonNode workItem(String login, Filed filed) {
        return client.get("/api/v1/work-items?limit=100", client.staff(login))
                .json()
                .path("items")
                .valueStream()
                .filter(item -> item.path("number").asString().equals(filed.number()))
                .findFirst()
                .orElseThrow();
    }
}
