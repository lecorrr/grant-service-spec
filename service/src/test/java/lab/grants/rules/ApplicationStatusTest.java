package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ApplicationStatusTest {
    @Test
    void movesAreTheArrowsOfTheDiagram() throws IOException {
        String diagram = Files.readString(Path.of("../analysis/uml/states.puml"));
        Set<String> arrows = Pattern.compile("^([A-Z_]+) --> ([A-Z_]+) ", Pattern.MULTILINE)
                .matcher(diagram)
                .results()
                .map(ApplicationStatusTest::arrow)
                .collect(Collectors.toSet());

        assertThat(arrows).hasSize(10);
        for (ApplicationStatus from : ApplicationStatus.values()) {
            for (ApplicationStatus to : ApplicationStatus.values()) {
                assertThat(from.canBecome(to)).as("%s to %s", from, to).isEqualTo(arrows.contains(from + " " + to));
            }
        }
    }

    private static String arrow(MatchResult found) {
        return found.group(1) + " " + found.group(2);
    }
}
