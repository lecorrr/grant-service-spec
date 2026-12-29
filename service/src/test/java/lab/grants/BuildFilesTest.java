package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** What several files have to agree on, because no tool reads it from one place. */
class BuildFilesTest {
    @Test
    void testsRunOnTheDatabaseOfTheStand() {
        String image = find("<postgres.image>(.+)</postgres.image>", "pom.xml");

        assertThat(find("image: (postgres:.+)@sha256:", "compose.yaml")).isEqualTo(image);
    }

    @Test
    void picturesAreDrawnByTheBrowserThatTheLibraryKnows() {
        String library = find("\"playwright-core\": \"(.+)\"", "tools/package.json");

        assertThat(find("mcr.microsoft.com/playwright:v(.+)-noble@sha256:", "Dockerfile"))
                .isEqualTo(library);
    }

    @Test
    void everyPartHasTheSameVersion() {
        String version = find("<artifactId>grant-service-spec</artifactId>\\s+<version>(.+)</version>", "pom.xml");

        assertThat(find("\"version\": \"(.+)\"", "tools/package.json")).isEqualTo(version);
        assertThat(find("camunda:versionTag=\"([^\"]+)\"", "analysis/processes/to-be.bpmn"))
                .isEqualTo(version);
        assertThat(find("## (\\S+)", "CHANGELOG.md")).isEqualTo(version);
    }

    private static String find(String pattern, String file) {
        try {
            Matcher found = Pattern.compile(pattern).matcher(Files.readString(Path.of("..", file)));
            assertThat(found.find()).as(pattern + " in " + file).isTrue();
            return found.group(1);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
