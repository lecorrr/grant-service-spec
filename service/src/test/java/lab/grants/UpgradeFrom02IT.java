package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpRequest.BodyPublishers;
import java.sql.SQLException;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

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

    @ParameterizedTest(name = "{1}")
    @DisplayName("AC-N10.1 An application goes on from the step at which it waited, and comes to its decision")
    @CsvSource({
        "99002031, check-registry",
        "99002051, 'check-registry, stopped by a mistake'",
        "99002021, registry-retry-pause",
        "99002111, ask-buildings-register",
        "99002121, buildings-retry-pause",
        "99002041, review-application",
        "99002061, 'review-application, reminded'",
        "99002071, correction-or-expiry",
        "99002081, explanation-or-expiry",
        "99002091, confirm-decision",
        "99002101, 'confirm-decision, reminded'"
    })
    void goesOn(String associationCode, String step) {
        Applicant applicant = upgrade.applicant(associationCode);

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
}
