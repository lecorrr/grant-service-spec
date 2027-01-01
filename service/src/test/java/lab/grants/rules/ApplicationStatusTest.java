package lab.grants.rules;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ApplicationStatusTest {
    @Test
    void movesAreTheArrowsOfTheDiagram() throws IOException {
        String diagram = Files.readString(Path.of("../analysis/uml/states.puml"));
        Map<String, List<String>> frames = find("(?ms)^state .* as ([A-Z_]+) \\{$(.*?)^}$", diagram)
                .collect(Collectors.toMap(
                        frame -> frame.group(1),
                        frame -> find(" as ([A-Z_]+)", frame.group(2))
                                .map(state -> state.group(1))
                                .toList()));
        // An arrow from a frame starts at every state inside.
        Set<String> arrows = find("(?m)^([A-Z_]+) --> ([A-Z_]+) ", diagram)
                .flatMap(arrow -> frames.getOrDefault(arrow.group(1), List.of(arrow.group(1))).stream()
                        .map(from -> from + " " + arrow.group(2)))
                .collect(Collectors.toSet());

        assertThat(arrows).hasSize(15);
        for (ApplicationStatus from : ApplicationStatus.values()) {
            for (ApplicationStatus to : ApplicationStatus.values()) {
                assertThat(from.canBecome(to)).as("%s to %s", from, to).isEqualTo(arrows.contains(from + " " + to));
            }
        }
    }

    private static Stream<MatchResult> find(String pattern, String text) {
        return Pattern.compile(pattern).matcher(text).results();
    }
}
