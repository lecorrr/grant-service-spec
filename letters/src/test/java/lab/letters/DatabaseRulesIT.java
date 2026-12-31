package lab.letters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Connection;
import java.sql.SQLException;
import lab.testkit.DatabaseRules;
import lab.testkit.LettersContract;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

class DatabaseRulesIT extends FullService implements DatabaseRules {
    @Override
    public Connection superuser() throws SQLException {
        return databaseSuperuser();
    }

    @Override
    public String schema() {
        return "public";
    }

    @Test
    void databaseKnowsTheWordsOfTheContract() throws SQLException {
        assertThat(wordsIn("letters_known_outcome"))
                .containsExactlyInAnyOrderElementsOf(LettersContract.schema("LetterFinished")
                        .at("/properties/outcome/enum")
                        .valueStream()
                        .map(JsonNode::asString)
                        .toList());
    }

    @ParameterizedTest(name = "The service cannot {0}")
    @ValueSource(
            strings = {
                "delete from letters",
                "truncate letters",
                "update letters set program = 'another'",
                "update letters set received_at = now()",
                "create table extra (id integer)",
                "delete from flyway_schema_history"
            })
    void serviceCannotLoseALetter(String statement) {
        assertThatThrownBy(() -> db.sql(statement).update())
                .rootCause()
                .message()
                .containsAnyOf("permission denied", "must be owner");
    }
}
