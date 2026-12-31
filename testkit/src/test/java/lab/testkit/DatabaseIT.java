package lab.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What deploy/postgres/databases.sh makes. */
class DatabaseIT {
    private static final Database POSTGRES = new Database();

    @BeforeAll
    static void start() {
        POSTGRES.start();
    }

    @ParameterizedTest(name = "{0} can use {1} and not {2}")
    @CsvSource({
        "grants_app, grants, letters",
        "grants_owner, grants, letters",
        "letters_app, letters, grants",
        "letters_owner, letters, grants"
    })
    void everyoneHasADatabaseOfTheirOwn(String user, String own, String others) throws SQLException {
        signIn(user, Passwords.of(user), own).close();

        assertThatThrownBy(() -> signIn(user, Passwords.of(user), others))
                .hasMessageContaining("permission denied for database \"" + others + "\"");
    }

    /** A volume of version 0.1 has one database, and its passwords may have been changed in .env. */
    @Test
    void madeAgainItAddsWhatIsMissingAndKeepsTheRest() throws SQLException {
        try (Connection superuser = POSTGRES.superuser(POSTGRES.address("grants"), "public");
                Statement statement = superuser.createStatement()) {
            statement.execute("create table kept (id integer)");
            statement.execute("alter role grants_app password 'an old one'");
            statement.execute("drop database letters");
            statement.execute("drop role letters_app, letters_owner");

            POSTGRES.makeDatabases();

            signIn("grants_app", Passwords.of("grants_app"), "grants").close();
            signIn("letters_app", Passwords.of("letters_app"), "letters").close();
            try (ResultSet kept = statement.executeQuery("select to_regclass('kept') is not null")) {
                kept.next();
                assertThat(kept.getBoolean(1)).isTrue();
            }
        }
    }

    private static Connection signIn(String user, String password, String database) throws SQLException {
        return DriverManager.getConnection("jdbc:postgresql://" + POSTGRES.address(database), user, password);
    }
}
