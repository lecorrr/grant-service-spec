package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.throwable;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lab.grants.cases.BuildingReply;
import lab.grants.cases.Calculation;
import lab.grants.cases.Finding;
import lab.grants.cases.Letter;
import lab.grants.cases.Review;
import lab.grants.cases.Submission;
import lab.grants.rules.ApplicationStatus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.core.io.ClassPathResource;

/** The rules that the database keeps whatever the service does: each of them is broken here once, and has to say so. */
class DatabaseRulesIT extends FullService {
    static Stream<Arguments> violations() {
        return violationsByConstraint().entrySet().stream()
                .map(violation -> Arguments.of(violation.getKey(), violation.getValue()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("violations")
    void everyRuleHolds(String constraint, String violation) throws SQLException {
        try (Connection superuser = superuser(database("grants"));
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

    /** A new constraint without its line in the file fails here. */
    @Test
    void noRuleIsForgotten() {
        List<String> constraints = db.sql("""
                        select conname from pg_constraint
                        where connamespace = 'grants'::regnamespace and contype in ('c', 'f', 'p', 'u', 'x')
                            and conrelid <> 'flyway_schema_history'::regclass
                            and conname not like '%\\_identity'
                            -- Follows from the primary key. Decisions refer to it.
                            and conname <> 'reviews_with_their_reviewer'
                        union
                        select i.relname from pg_index x join pg_class i on i.oid = x.indexrelid
                        where i.relnamespace = 'grants'::regnamespace and x.indisunique and x.indpred is not null""").query(String.class).list();

        assertThat(violationsByConstraint().keySet()).containsExactlyInAnyOrderElementsOf(constraints);
    }

    static Stream<Arguments> words() {
        return Stream.of(
                Arguments.of("applications_known_status", ApplicationStatus.values()),
                Arguments.of("equipment_items_known_kind", Submission.EquipmentKind.values()),
                Arguments.of("registry_findings_known_code", Finding.values()),
                Arguments.of("building_checks_known_status", BuildingReply.Status.values()),
                Arguments.of("calculations_known_floors_source", Calculation.Source.values()),
                Arguments.of("reviews_known_outcome", Review.Outcome.values()),
                Arguments.of("reviews_known_ground", Review.GroundCode.values()),
                Arguments.of("defects_known_code", Review.DefectCode.values()),
                Arguments.of("letters_known_outcome", Letter.Outcome.values()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("words")
    void databaseKnowsTheWordsOfTheService(String constraint, Enum<?>[] words) {
        String definition = db.sql("select pg_get_constraintdef(oid) from pg_constraint where conname = :name")
                .param("name", constraint)
                .query(String.class)
                .single();

        assertThat(Pattern.compile("'([A-Z_]+)'").matcher(definition).results().map(word -> word.group(1)))
                .containsExactlyInAnyOrderElementsOf(
                        Arrays.stream(words).map(Enum::name).toList());
    }

    @Test
    void typesNamesAndIndexesFollowTheRules() {
        List<String> broken = db.sql("""
                        select conrelid::regclass || '.' || conname || ': foreign key without an index'
                        from pg_constraint k
                        where contype = 'f' and connamespace = 'grants'::regnamespace and not exists (
                            select from pg_index i
                            where i.indrelid = k.conrelid and i.indpred is null and i.indkey[0] = any (k.conkey))
                        union all
                        select conrelid::regclass || '.' || conname || ': check without a name of its own'
                        from pg_constraint
                        where contype = 'c' and connamespace = 'grants'::regnamespace and conname ~ '_check\\d*$'
                        union all
                        select attrelid::regclass || '.' || attname || ': type ' || format_type(atttypid, atttypmod)
                        from pg_attribute a join pg_class t on t.oid = a.attrelid
                        where t.relkind in ('r', 'p') and t.relnamespace = 'grants'::regnamespace
                            and t.relname <> 'flyway_schema_history' and attnum > 0 and not attisdropped
                            and atttypid in ('timestamp'::regtype, 'bpchar'::regtype, 'varchar'::regtype,
                                'money'::regtype, 'real'::regtype, 'float8'::regtype, 'numeric'::regtype)""").query(String.class).list();

        assertThat(broken).isEmpty();
    }

    @ParameterizedTest(name = "AC-N02.1 AC-13.2 The service cannot {0}")
    @ValueSource(
            strings = {
                "update history set what = 'інше'",
                "delete from history",
                "truncate history",
                "update messages set text = 'інше'",
                "update letters set subject = 'інше'",
                "delete from letters",
                "update decisions set amount_kopecks = 100",
                "delete from decisions",
                "update reviews set comment = 'інше'",
                "update application_versions set phone = '+380000000000'",
                "delete from registry_requests",
                "delete from building_checks",
                "delete from applications",
                "alter table decisions drop constraint decisions_confirmed_by_somebody_else",
                "drop table history",
                "create table grants.extra (id integer)",
                "create table public.extra (id integer)",
                "delete from flyway_schema_history"
            })
    void serviceCannotRewriteThePast(String statement) {
        assertThatThrownBy(() -> db.sql(statement).update())
                .rootCause()
                .message()
                .containsAnyOf("permission denied", "must be owner");
    }

    /** What the service may change at all. Everything else it can only add. */
    @Test
    @DisplayName("AC-N02.1 The columns that the service may change")
    void onlyTheseColumnsChange() {
        List<String> columns = db.sql("""
                        select table_name || '.' || column_name from information_schema.column_privileges
                        where table_schema = 'grants' and grantee = 'grants_app' and privilege_type = 'UPDATE'""").query(String.class).list();

        assertThat(columns)
                .containsExactlyInAnyOrder(
                        "numbers.last",
                        "applications.status",
                        "applications.decide_by",
                        "applications.reminded_on",
                        "registry_checks.finished_at",
                        "registry_checks.outcome",
                        "registry_checks.name",
                        "registry_checks.state",
                        "registry_checks.state_text",
                        "registry_checks.legal_form_code",
                        "registry_checks.legal_form_name",
                        "registry_requests.finished_at",
                        "registry_requests.failure",
                        "building_checks.finished_at",
                        "building_checks.outcome",
                        "building_checks.failure",
                        "building_checks.status",
                        "building_checks.address",
                        "building_checks.floors",
                        "hearings.explained_at",
                        "hearings.explanation",
                        "letters.handed_over_at",
                        "letters.finished_at",
                        "letters.outcome",
                        "letters.reason");
    }

    /** "-- constraint", then the statement that breaks it; one per paragraph. */
    private static Map<String, String> violationsByConstraint() {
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
        try {
            return new ClassPathResource("database-rules/" + name).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
