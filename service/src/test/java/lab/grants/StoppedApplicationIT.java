package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.startsWith;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.operaton.bpm.engine.RuntimeService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;

/** The mistake here is a right that a migration forgot to give. */
class StoppedApplicationIT extends FullService {
    @Autowired
    ApplicationRunner stoppedApplications;

    @Autowired
    RuntimeService engine;

    @AfterEach
    void repairTheRights() throws SQLException {
        execute("grant insert on registry_checks to grants_app");
        execute("grant update (reminded_on) on applications to grants_app");
    }

    @Test
    @DisplayName("AC-N03.2 A check that our own mistake has stopped goes on after the next start")
    void checkGoesOn() throws Exception {
        execute("revoke insert on registry_checks from grants_app");
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> {
            clock.forward(Duration.ofMinutes(1));
            return hasStopped(filed);
        });

        repairTheRights();
        stoppedApplications.run(new DefaultApplicationArguments());

        awaitStatus(filed, "IN_REVIEW");
        assertThat(hasStopped(filed)).isFalse();
    }

    @Test
    @DisplayName("AC-N03.2 A timer that our own mistake has stopped goes on after the next start")
    void timerGoesOn() throws Exception {
        Filed filed = inReview();
        execute("revoke update (reminded_on) on applications from grants_app");
        forwardTo(filed.decideBy().minusDays(5));
        await().until(() -> hasStopped(filed));

        repairTheRights();
        stoppedApplications.run(new DefaultApplicationArguments());

        await().until(
                        () -> texts(caseFile(filed).path("history"), "text").getLast(),
                        startsWith("Нагадування про строк"));
        assertThat(hasStopped(filed)).isFalse();
    }

    /** What Cockpit shows as an incident. */
    private boolean hasStopped(Filed filed) {
        return engine.createProcessInstanceQuery()
                        .processInstanceBusinessKey(filed.number())
                        .withIncident()
                        .count()
                > 0;
    }

    private static void execute(String statement) throws SQLException {
        try (Connection superuser = superuser(database("grants"));
                Statement sql = superuser.createStatement()) {
            sql.execute(statement);
        }
    }
}
