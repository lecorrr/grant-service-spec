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
    private static final String WHAT_IT_MADE = """
            select concat_ws(', ',
                (select count(*) || ' versions' from grants.flyway_schema_history where version is not null),
                (select string_agg(id_, ' and ' order by id_) from act_id_user),
                (select count(*) || ' rights' from act_ru_authorization))""";

    /** The stand runs it at every start. */
    @Test
    void secondRunChangesOnlyThePassword() throws SQLException {
        String database = FullService.emptyDatabase("migrated_twice");
        FullService.migrate(database, "First-password-1");
        String made = read(database, WHAT_IT_MADE);
        String password = read(database, "select pwd_ from act_id_user where id_ = 'observer'");

        FullService.migrate(database, "Second-password-2");

        assertThat(made).isEqualTo("4 versions, nobody and observer, 7 rights");
        assertThat(read(database, WHAT_IT_MADE)).isEqualTo(made);
        assertThat(read(database, "select pwd_ from act_id_user where id_ = 'observer'"))
                .isNotEqualTo(password);
    }

    /** Somebody started a new release and forgot its migration. */
    @Test
    void serviceDoesNotStartOnADatabaseOfAnEarlierVersion() throws SQLException {
        String database = FullService.emptyDatabase("of_an_earlier_version");
        FullService.migrate(database, FullService.OBSERVER_PASSWORD, "--spring.flyway.target=1");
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
