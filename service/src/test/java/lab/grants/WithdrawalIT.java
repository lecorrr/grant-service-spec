package lab.grants;

import static java.time.temporal.ChronoUnit.MINUTES;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.sql.SQLException;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import lab.grants.rules.ApplicationStatus;
import lab.registers.Mode;
import lab.registers.Subject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.operaton.bpm.engine.RuntimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import tools.jackson.databind.JsonNode;

@ExtendWith(OutputCaptureExtension.class)
class WithdrawalIT extends FullService {
    @Autowired
    RuntimeService engine;

    @ParameterizedTest(name = "AC-17.1 {0} is no obstacle: the application is withdrawn, and its case is closed")
    @EnumSource(names = {"REGISTERED", "IN_REVIEW", "SUSPENDED", "HEARING", "AWAITING_DECISION"})
    void anythingBeforeTheDecision(ApplicationStatus status) {
        Filed filed = waiting(status);

        accepted(withdraw(filed));

        JsonNode card = client.get(filed.pathInVersion2(), filed.token()).json();
        assertThat(card.path("status").asString()).isEqualTo("WITHDRAWN");
        assertThat(card.path("next").path("actor").asString()).isEqualTo("NOBODY");
        assertThat(card.path("messages").path(0).path("text").asString()).contains(filed.number(), "відкликано");
        assertThat(engine.createProcessInstanceQuery()
                        .processInstanceBusinessKey(filed.number())
                        .count())
                .isZero();
    }

    @Test
    @DisplayName("AC-17.2 What is decided, or withdrawn already, cannot be withdrawn")
    void nothingAfterTheDecision() {
        Filed approved = awaitingDecision();
        decide(approved, Samples.CONFIRM);
        Filed withdrawn = inReview();
        accepted(withdraw(withdrawn));

        refused(withdraw(approved), 409, "WRONG_STATUS");
        refused(withdraw(withdrawn), 409, "WRONG_STATUS");

        assertThat(status(approved)).isEqualTo("APPROVED");
        assertThat(card(withdrawn).path("messages")).hasSize(2);
    }

    @Test
    @DisplayName("AC-17.2 A withdrawal that meets the decision learns that it came too late")
    void decisionWasFaster() throws SQLException {
        Filed filed = awaitingDecision();
        CompletableFuture<Client.Answer> decision;
        CompletableFuture<Client.Answer> withdrawal;
        try (Barrier whileTheDecisionGetsItsNumber = Barrier.at("numbers")) {
            decision = CompletableFuture.supplyAsync(
                    () -> client.post(filed.path() + "/decisions", client.staff("verbytskyi"), Samples.CONFIRM));
            whileTheDecisionGetsItsNumber.awaitWaiting(1);
            withdrawal = CompletableFuture.supplyAsync(() -> withdraw(filed));
            whileTheDecisionGetsItsNumber.awaitWaiting(2);
        }

        accepted(decision.join());
        refused(withdrawal.join(), 409, "WRONG_STATUS");
        assertThat(status(filed)).isEqualTo("APPROVED");
    }

    @Test
    @DisplayName("AC-17.3 After a withdrawal the association files a new application at once")
    void nextOneIsWelcome() {
        Subject association = Samples.association();
        Filed first = file(association, Samples.application(today()));
        accepted(withdraw(first));

        Filed second = file(association, Samples.application(today()));

        JsonNode own = client.get("/api/v2/applications", second.token()).json().path("items");
        assertThat(texts(own, "number")).containsExactly(second.number(), first.number());
        assertThat(texts(own, "status")).last().isEqualTo("WITHDRAWN");
    }

    @Test
    @DisplayName("AC-17.4 The specialist has it in the queue no more, and the case says who withdrew it and when")
    void agencySeesWhatHappened() {
        Filed filed = inReview();
        Filed other = inReview();
        accepted(withdraw(filed));
        String specialist = client.staff("ilnytskyi");

        JsonNode queue =
                client.get("/api/v2/work-items?limit=100", specialist).json().path("items");
        assertThat(texts(queue, "number")).contains(other.number()).doesNotContain(filed.number());
        JsonNode last = client.get(filed.pathInVersion2() + "/case", specialist)
                .json()
                .path("history")
                .valueStream()
                .toList()
                .getLast();
        assertThat(last.path("actor").asString()).isEqualTo("заявник");
        assertThat(last.path("text").asString()).isEqualTo("Заяву відкликано.");
        assertThat(Instant.parse(last.path("at").asString())).isCloseTo(clock.instant(), within(1, MINUTES));
        refused(client.post(filed.path() + "/reviews", specialist, Samples.APPROVE), 409, "WRONG_STATUS");
    }

    @Test
    @DisplayName("AC-17.1 The answer of a register that comes in the same moment changes nothing and alarms nobody")
    void answerComesTooLate(CapturedOutput output) throws SQLException {
        Filed filed;
        try (Barrier whileTheAnswerIsWrittenDown = Barrier.at("registry_findings")) {
            filed = file(Samples.association().inState(3, "припинено"), Samples.application(today()));
            whileTheAnswerIsWrittenDown.awaitWaiting(1);
            accepted(withdraw(filed));
        }

        Filed next = inReview();
        assertThat(texts(caseFile(filed).path("history"), "text")).last().isEqualTo("Заяву відкликано.");
        assertThat(caseFile(filed).path("findings").isEmpty()).isTrue();
        assertThat(output)
                .contains(filed.number() + " came too late")
                .doesNotContain("attempts left")
                .doesNotContain(next.number() + " came too late");
    }

    private Client.Answer withdraw(Filed filed) {
        return client.post(filed.pathInVersion2() + "/withdrawal", filed.token(), "");
    }

    private Filed waiting(ApplicationStatus status) {
        if (status == ApplicationStatus.REGISTERED) {
            REGISTERS.edr().set(Mode.FAULT);
            return file(Samples.association(), Samples.application(today()));
        }
        Filed filed = inReview();
        switch (status) {
            case SUSPENDED -> review(filed, Samples.suspend("CONTACT"));
            case HEARING -> review(filed, Samples.refuse("NOT_ACTIVE"));
            case AWAITING_DECISION -> review(filed, Samples.APPROVE);
            default -> {}
        }
        assertThat(status(filed)).isEqualTo(status.name());
        return filed;
    }
}
