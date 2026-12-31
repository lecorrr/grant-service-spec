package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.Map;
import lab.testkit.OwnProcess;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;

class MigrationIT {
    @Test
    void serviceDoesNotStartWithoutItsTables() throws SQLException {
        Map<String, String> settings = new HashMap<>(FullService.serviceSettings());
        settings.put("LETTERS_DB", FullService.POSTGRES.empty("without_tables", "letters_owner"));
        settings.put("server.port", "0");

        try (OwnProcess service = OwnProcess.start(LettersApplication.class, settings)) {
            assertThat(service.exitValue()).isEqualTo(1);
            assertThat(service.log()).contains(FlywayValidateException.class.getName());
        }
    }
}
