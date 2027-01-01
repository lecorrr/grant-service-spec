package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import lab.grants.cases.BuildingFinding;
import lab.grants.cases.BuildingReply;
import lab.grants.cases.Calculation;
import lab.grants.cases.Finding;
import lab.grants.cases.Letter;
import lab.grants.cases.Review;
import lab.grants.cases.Submission;
import lab.grants.rules.ApplicationStatus;
import lab.testkit.DatabaseRules;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class DatabaseRulesIT extends FullService implements DatabaseRules {
    @Override
    public Connection superuser() throws SQLException {
        return superuser(database("grants"));
    }

    @Override
    public String schema() {
        return "grants";
    }

    static Stream<Arguments> words() {
        return Stream.of(
                Arguments.of("applications_known_status", ApplicationStatus.values()),
                Arguments.of("equipment_items_known_kind", Submission.EquipmentKind.values()),
                Arguments.of("registry_findings_known_code", Finding.values()),
                Arguments.of("building_findings_known_code", BuildingFinding.values()),
                Arguments.of("building_checks_known_status", BuildingReply.Status.values()),
                Arguments.of("calculations_known_floors_source", Calculation.Source.values()),
                Arguments.of("reviews_known_outcome", Review.Outcome.values()),
                Arguments.of("reviews_known_ground", Review.GroundCode.values()),
                Arguments.of("defects_known_code", Review.DefectCode.values()),
                Arguments.of("letters_known_outcome", Letter.Outcome.values()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("words")
    void databaseKnowsTheWordsOfTheService(String constraint, Enum<?>[] words) throws SQLException {
        assertThat(wordsIn(constraint))
                .containsExactlyInAnyOrderElementsOf(
                        Arrays.stream(words).map(Enum::name).toList());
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
                "update decisions set outcome = 'APPROVED'",
                "delete from decisions",
                "update funded_buildings set amount_kopecks = 100",
                "delete from funded_buildings",
                "update reviews set comment = 'інше'",
                "update application_versions set phone = '+380000000000'",
                "delete from registry_requests",
                "delete from building_checks",
                "delete from applications",
                "insert into calendar_exceptions (day, reason) values ('2099-01-01', 'свято')",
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
                        "applications.extended_on",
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
                        "suspensions.correct_by",
                        "hearings.explain_by",
                        "hearings.explained_at",
                        "hearings.explanation",
                        "letters.handed_over_at",
                        "letters.finished_at",
                        "letters.outcome",
                        "letters.reason",
                        "version1_callers.last_call_on");
    }
}
