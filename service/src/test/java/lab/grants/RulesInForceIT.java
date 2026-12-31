package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import lab.registers.Mode;
import org.junit.jupiter.api.Test;
import org.operaton.bpm.engine.RepositoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;

class RulesInForceIT extends FullService {
    @Autowired
    RepositoryService engine;

    /** The programme pays 1 % from now on, and one application is already on its way. */
    @Test
    void applicationIsJudgedByTheTablesItBeganWith() throws IOException {
        REGISTERS.edr().set(Mode.FAULT);
        Filed filed = file(Samples.association(), Samples.application(today()));
        await().until(() -> !questionsAbout(filed).isEmpty());
        String table = new ClassPathResource("processes/grant-amount.dmn").getContentAsString(StandardCharsets.UTF_8);
        String deployment = engine.createDeployment()
                .addString("processes/grant-amount.dmn", table.replace("<text>70</text>", "<text>1</text>"))
                .deploy()
                .getId();

        try {
            REGISTERS.edr().set(Mode.UP);
            clock.forward(Duration.ofMinutes(15));
            awaitStatus(filed, "IN_REVIEW");
        } finally {
            engine.deleteDeployment(deployment, true);
        }

        assertThat(caseFile(filed).path("calculation").path("sharePercent").asInt())
                .isEqualTo(70);
    }
}
