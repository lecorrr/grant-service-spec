package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class DutyPageTest {
    /** On the page an ellipsis stands for whatever changes. */
    private static final String CODE = Stream.of("service", "letters", "broker")
            .map(DutyPageTest::codeOf)
            .collect(Collectors.joining())
            .replace("\\\"", "\"")
            .replace("{}", "…");

    @Test
    @DisplayName("AC-N08.3 Every warning of the services is explained on the page")
    void everyWarningIsExplained() {
        List<String> warnings = DutyPage.all("LOG\\.(?:warn|error)\\(\\s*\"(.+?)\", ", CODE);

        assertThat(warnings).hasSize(10);
        assertThat(DutyPage.quoted("Що пишуть у журналах")).containsAll(warnings);
    }

    @Test
    @DisplayName("AC-N08.3 The page explains nothing that the services do not say any more")
    void everyQuoteIsInTheCode() {
        assertThat(DutyPage.quoted("Що пишуть у журналах"))
                .allSatisfy(line -> assertThat(CODE).contains('"' + line + '"'));
        assertThat(List.of(
                        "no connection", "no answer in time", "the broker has not taken it", "no word of how it ended"))
                .allSatisfy(error -> assertThat(CODE).contains('"' + error + '"'))
                .allSatisfy(error -> assertThat(DutyPage.quoted("Хто мовчить")).contains(error));
    }

    private static String codeOf(String module) {
        try (Stream<Path> files = Files.walk(Path.of("..", module, "src/main/java"))) {
            return files.filter(file -> file.toString().endsWith(".java"))
                    .map(DutyPage::read)
                    .collect(Collectors.joining());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
