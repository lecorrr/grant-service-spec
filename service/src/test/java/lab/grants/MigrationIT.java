package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Test;

class MigrationIT {
    /** The stand runs it at every start. */
    @Test
    void secondRunChangesNothing() throws SQLException {
        String database = FullService.emptyDatabase("migrated_twice");
        FullService.migrate(database);

        FullService.migrate(database);

        assertThat(read(database, "select count(*) from grants.flyway_schema_history where version is not null"))
                .isEqualTo("1");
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
