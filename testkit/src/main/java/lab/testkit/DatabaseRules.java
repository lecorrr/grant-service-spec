package lab.testkit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.throwable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;

/**
 * The rules that a database keeps whatever its service does. Each is broken here once, and has to say so. The service
 * brings two files: database-rules/violations.sql has a paragraph for each rule, "-- constraint" and the statement that
 * breaks it, and rows.sql makes the rows for them.
 */
public interface DatabaseRules {
    /** To the database of the service, with its tables found by their names alone. */
    Connection superuser() throws SQLException;

    /** Where the tables of the service are. */
    String schema();

    static Stream<Arguments> violations() {
        return byConstraint().entrySet().stream()
                .map(violation -> Arguments.of(violation.getKey(), violation.getValue()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("lab.testkit.DatabaseRules#violations")
    default void everyRuleHolds(String constraint, String violation) throws SQLException {
        try (Connection superuser = superuser();
                Statement statement = superuser.createStatement()) {
            superuser.setAutoCommit(false);
            statement.execute(script("rows.sql"));

            assertThatThrownBy(() -> statement.execute(violation))
                    .asInstanceOf(throwable(PSQLException.class))
                    .extracting(error -> error.getServerErrorMessage().getConstraint())
                    .isEqualTo(constraint);
            superuser.rollback();
        }
    }

    /** A new constraint without its paragraph fails here. */
    @Test
    default void noRuleIsForgotten() throws SQLException {
        List<String> constraints = read("""
                select conname from pg_constraint c
                where connamespace = '%1$s'::regnamespace and contype in ('c', 'f', 'p', 'u', 'x')
                    and conrelid <> 'flyway_schema_history'::regclass and conname !~ '_identity$'
                    -- Has the primary key in it, so it cannot be broken alone.
                    and not (contype = 'u' and conkey @> (
                        select conkey from pg_constraint k where k.conrelid = c.conrelid and k.contype = 'p'))
                union
                select i.relname from pg_index x join pg_class i on i.oid = x.indexrelid
                where i.relnamespace = '%1$s'::regnamespace and x.indisunique and x.indpred is not null""");

        assertThat(byConstraint().keySet()).containsExactlyInAnyOrderElementsOf(constraints);
    }

    @Test
    default void typesNamesAndIndexesFollowTheRules() throws SQLException {
        List<String> broken = read("""
                select conrelid::regclass || '.' || conname || ': foreign key without an index'
                from pg_constraint k
                where contype = 'f' and connamespace = '%1$s'::regnamespace and not exists (
                    select from pg_index i
                    where i.indrelid = k.conrelid and i.indpred is null and i.indkey[0] = any (k.conkey))
                union all
                select conrelid::regclass || '.' || conname || ': check without a name of its own'
                from pg_constraint
                where contype = 'c' and connamespace = '%1$s'::regnamespace and conname ~ '_check\\d*$'
                union all
                select attrelid::regclass || '.' || attname || ': type ' || format_type(atttypid, atttypmod)
                from pg_attribute a join pg_class t on t.oid = a.attrelid
                where t.relkind in ('r', 'p') and t.relnamespace = '%1$s'::regnamespace
                    and t.relname <> 'flyway_schema_history' and attnum > 0 and not attisdropped
                    and atttypid in ('timestamp'::regtype, 'bpchar'::regtype, 'varchar'::regtype,
                        'money'::regtype, 'real'::regtype, 'float8'::regtype, 'numeric'::regtype)""");

        assertThat(broken).isEmpty();
    }

    /** The words that a check of the kind "outcome in ('A', 'B')" lets through. */
    default List<String> wordsIn(String constraint) throws SQLException {
        String definition =
                read("select pg_get_constraintdef(oid) from pg_constraint where connamespace = '%s'::regnamespace"
                                + " and conname = '" + constraint + "'")
                        .getFirst();
        return Pattern.compile("'([A-Z_]+)'")
                .matcher(definition)
                .results()
                .map(word -> word.group(1))
                .toList();
    }

    private List<String> read(String query) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Connection superuser = superuser();
                Statement statement = superuser.createStatement();
                ResultSet found = statement.executeQuery(query.formatted(schema()))) {
            while (found.next()) {
                rows.add(found.getString(1));
            }
        }
        return rows;
    }

    private static Map<String, String> byConstraint() {
        Map<String, String> violations = new TreeMap<>();
        for (String paragraph : script("violations.sql").split("\n\n", -1)) {
            String[] parts = paragraph.strip().split("\n", 2);
            assertThat(violations.put(parts[0].substring("-- ".length()), parts[1]))
                    .as(parts[0])
                    .isNull();
        }
        return violations;
    }

    private static String script(String name) {
        try (InputStream file = DatabaseRules.class.getResourceAsStream("/database-rules/" + name)) {
            return new String(Objects.requireNonNull(file, name).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
