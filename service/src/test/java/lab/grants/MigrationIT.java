package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.flywaydb.core.api.exception.FlywayValidateException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;

class MigrationIT {
    /** The stand runs it at every start. */
    @Test
    void secondRunChangesNothing() throws SQLException {
        String database = FullService.emptyDatabase("migrated_twice");
        FullService.migrate(database);

        FullService.migrate(database);

        assertThat(read(database, "select count(*) from grants.flyway_schema_history where version is not null"))
                .isEqualTo("4");
    }

    /** Somebody started a new release and forgot its migration. */
    @Test
    void serviceDoesNotStartOnADatabaseOfAnEarlierVersion() throws SQLException {
        String database = FullService.emptyDatabase("of_an_earlier_version");
        FullService.migrate(database, "--spring.flyway.target=1");
        String[] settings = FullService.serviceSettings(database).entrySet().stream()
                .map(setting -> "--" + setting.getKey() + "=" + setting.getValue())
                .toArray(String[]::new);

        assertThatThrownBy(() -> new SpringApplicationBuilder(GrantServiceApplication.class)
                        .profiles("stand")
                        .run(settings))
                .hasRootCauseInstanceOf(FlywayValidateException.class);
    }

    private static String read(String database, String query) throws SQLException {
        try (Connection superuser = FullService.superuser(database);
                Statement statement = superuser.createStatement();
                ResultSet rows = statement.executeQuery(query)) {
            rows.next();
            return rows.getString(1);
        }
    }
}
