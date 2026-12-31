package lab.testkit;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.dataformat.yaml.YAMLMapper;

/** What the services at both ends of the broker have promised each other: letters.asyncapi.yaml and its examples. */
public final class LettersContract {
    static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Path INTEGRATIONS = Path.of("../analysis/integrations");
    private static final JsonNode CONTRACT =
            YAMLMapper.builder().build().readTree(read(INTEGRATIONS.resolve("letters.asyncapi.yaml")));

    private LettersContract() {}

    /** What is wrong with an event of ours. The contract lets others add fields, but every one of ours is in there. */
    public static List<String> mistakesIn(JsonNode event, String type) {
        JsonNode definition = schema(type);
        Schema schema =
                SchemaRegistry.withDefaultDialect(SpecificationVersion.DRAFT_7).getSchema(definition);
        List<String> mistakes =
                new ArrayList<>(schema
                        .validate(
                                event,
                                context -> context.executionConfig(config -> config.formatAssertionsEnabled(true)))
                        .stream()
                        .map(Error::toString)
                        .toList());
        event.propertyNames().stream()
                .filter(name -> !definition.path("properties").has(name))
                .map(name -> name + ": not in the contract")
                .forEach(mistakes::add);
        return mistakes;
    }

    public static JsonNode schema(String type) {
        return CONTRACT.at("/components/schemas/" + type);
    }

    public static ObjectNode example(String name) {
        return (ObjectNode) JSON.readTree(read(INTEGRATIONS.resolve("examples").resolve(name + ".json")));
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
