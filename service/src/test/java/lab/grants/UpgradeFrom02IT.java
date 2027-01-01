package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest.BodyPublishers;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** Applications of version 0.2 that wait at every step of its process where one can wait. */
class UpgradeFrom02IT {
    private static final LocalDate LAST_DAY_OF_THE_OLD_VERSION = LocalDate.of(2027, 2, 22);

    private static Upgrade upgrade;

    /** A day later the pauses are over, and nobody takes the questions of the old version for questions that go on. */
    @BeforeAll
    static void upgrade() throws SQLException {
        upgrade = Upgrade.from("0.2");
        Client client = upgrade.service().client();
        FullService.accepted(
                client.send(client.request("/stand/clock").POST(BodyPublishers.ofString("{\"days\": 1}"))));
    }

    @AfterAll
    static void stop() {
        upgrade.close();
    }

    @Test
    @DisplayName("AC-N10.1 No application stays with the model of the old version")
    void everybodyHasMoved() throws SQLException {
        assertThat(upgrade.leftBehind()).isZero();
    }

    /** Two associations wait at each step. Only the last digit of their codes differs. */
    static Stream<Arguments> steps() {
        return Stream.of(
                Arguments.of("check-registry", "9900203"),
                Arguments.of("check-registry, stopped by a mistake", "9900205"),
                Arguments.of("registry-retry-pause", "9900202"),
                Arguments.of("ask-buildings-register", "9900211"),
                Arguments.of("buildings-retry-pause", "9900212"),
                Arguments.of("review-application", "9900204"),
                Arguments.of("review-application, reminded", "9900206"),
                Arguments.of("correction-or-expiry", "9900207"),
                Arguments.of("explanation-or-expiry", "9900208"),
                Arguments.of("confirm-decision", "9900209"),
                Arguments.of("confirm-decision, reminded", "9900210"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("steps")
    @DisplayName("AC-N10.1 An application goes on from the step at which it waited, and comes to its decision")
    void goesOn(String step, String codes) {
        Applicant applicant = upgrade.applicant(codes + 1);

        switch (applicant.status()) {
            case "SUSPENDED" -> applicant.post("/corrections", Samples.application(LAST_DAY_OF_THE_OLD_VERSION));
            case "HEARING" -> applicant.post("/explanations", Samples.explanation("Генератор живить лише насоси."));
            default -> {}
        }
        if (!applicant.status().equals("AWAITING_DECISION")) {
            applicant.awaitStatus("IN_REVIEW");
            applicant.review(Samples.APPROVE);
        }
        applicant.decide(Samples.CONFIRM);

        assertThat(applicant.status()).as(step).isEqualTo("APPROVED");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("steps")
    @DisplayName("AC-N10.2 An application can be withdrawn at whatever step the old version has left it")
    void canBeWithdrawn(String step, String codes) {
        Applicant applicant = upgrade.applicant(codes + 2);

        applicant.withdraw();

        assertThat(applicant.caseInVersion2().path("status").asString())
                .as(step)
                .isEqualTo("WITHDRAWN");
    }
}
