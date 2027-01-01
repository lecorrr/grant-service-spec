package lab.grants;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

/** analysis/duty.md: it quotes what the services say, and somebody will search it in a hurry. */
final class DutyPage {
    private static final String TEXT = read(Path.of("../analysis/duty.md"));

    private DutyPage() {}

    /** The code in the second column of the table under this heading. */
    static List<String> quoted(String heading) {
        return all("(?m)^\\| .+? \\| (.+?) \\| ", section(heading)).stream()
                .flatMap(cell -> all("`(.+?)`", cell).stream())
                .toList();
    }

    /** The code under this heading. */
    static String example(String heading, String language) {
        return first("(?s)```" + language + "\n(.+?)```", section(heading));
    }

    static List<String> all(String pattern, String text) {
        return Pattern.compile(pattern)
                .matcher(text)
                .results()
                .map(match -> match.group(1))
                .toList();
    }

    static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String section(String heading) {
        return first("(?s)\n## " + heading + "\n(.+?)(?=\n## |\\z)", TEXT);
    }

    private static String first(String pattern, String text) {
        MatchResult found =
                Pattern.compile(pattern).matcher(text).results().findFirst().orElseThrow();
        return found.group(1);
    }
}
