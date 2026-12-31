package lab.grants.registry;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import lab.grants.cases.BuildingReply;
import lab.grants.cases.BuildingReply.Status;
import lab.registers.Building;
import lab.registers.Mode;
import lab.registers.Registers;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/** The examples of analysis/integrations are what the code really reads. */
class BuildingsTest {
    private static final Path EXAMPLES = Path.of("../analysis/integrations/examples");
    private static final InetSocketAddress ANY_PORT = new InetSocketAddress(InetAddress.getLoopbackAddress(), 0);
    private static final String IDENTIFIER = "99000002800000012026011530000028";

    static Stream<Arguments> examples() {
        return Stream.of(
                Arguments.of(
                        "building-found.json",
                        IDENTIFIER,
                        new BuildingReply.Found(Status.ACTIVE, "м. Київ, вул. Прикладна, 12", 9)),
                Arguments.of(
                        "building-floors-unknown.json",
                        "99000004000000012026011530000040",
                        new BuildingReply.Found(Status.ACTIVE, "м. Харків, просп. Прикладний, 101", null)),
                Arguments.of(
                        "building-cancelled.json",
                        "99000006300000012025060230000063",
                        new BuildingReply.Found(Status.CANCELLED, "м. Черкаси, вул. Набережна, 12", 10)),
                Arguments.of(
                        "building-not-found.json", "99000009200000012026011530000092", new BuildingReply.NotFound()));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examples")
    void readsTheExamples(String example, String identifier, BuildingReply reply) throws IOException {
        assertThat(answered(200, Files.readString(EXAMPLES.resolve(example)), identifier))
                .isEqualTo(reply);
    }

    @ParameterizedTest(name = "AC-21.2 {4}: {0} {1}")
    @CsvSource(
            delimiter = '|',
            quoteCharacter = '`',
            value = {
                "200 | \"identifier\": \"99       | \"identifier\": \"01      | answers about another building   | another building",
                "200 | \"found\": true,            | ``                          | does not say whether it is found | nothing",
                "200 | \"found\": true,            | \"found\": \"yes\",        | not the JSON of the contract     | words for yes",
                "200 | \"building\":               | \"house\":                 | found, but nothing about it      | another field",
                "200 | \"status\": \"ACTIVE\"      | \"status\": \"BURNT\"      | unknown status                   | unknown status",
                "200 | \"status\": \"ACTIVE\",     | ``                          | unknown status                   | no status",
                "200 | м. Київ, вул. Прикладна, 12 | ` `                         | no address                       | blank address",
                "200 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": 0    | impossible number of floors      | no floors at all",
                "200 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": 201  | impossible number of floors      | above the clouds",
                "200 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": 9.5  | not the JSON of the contract     | half a floor",
                "200 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": \"9\" | not the JSON of the contract    | text for a number",
                "200 | {                           | <html>                      | not the JSON of the contract     | a web page",
                "404 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": 8    | status 404                       | a refusal",
                "503 | \"floorsAboveGround\": 9    | \"floorsAboveGround\": 8    | status 503                       | a register that is down",
            })
    void answerThatBreaksTheContractIsNoAnswer(int status, String part, String broken, String why, String name)
            throws IOException {
        String good = Files.readString(EXAMPLES.resolve("building-found.json"));
        String bad = good.replace(part, broken);
        assertThat(bad).isNotEqualTo(good);

        assertThat(answered(status, bad, IDENTIFIER)).isEqualTo(new BuildingReply.Unavailable(why));
    }

    @Test
    void whatTheRegisterAddsLaterIsNotLookedAt() throws IOException {
        String later = Files.readString(EXAMPLES.resolve("building-found.json"))
                .replace("\"status\"", "\"builtIn\": 1978, \"status\"");

        assertThat(answered(200, later, IDENTIFIER))
                .isEqualTo(new BuildingReply.Found(Status.ACTIVE, "м. Київ, вул. Прикладна, 12", 9));
    }

    @Test
    void theSimulatorUnderstandsTheQuestion() {
        try (Registers registers = registers()) {
            assertThat(buildings(registers).ask(IDENTIFIER, UUID.randomUUID()))
                    .isEqualTo(new BuildingReply.Found(Status.ACTIVE, "м. Київ, вул. Прикладна, 12", 9));
            assertThat(buildings(registers).ask("99000009200000012026011530000092", UUID.randomUUID()))
                    .isEqualTo(new BuildingReply.NotFound());
        }
    }

    @ParameterizedTest(name = "AC-21.2 {0} is no answer")
    @EnumSource(value = Mode.class, mode = EnumSource.Mode.EXCLUDE, names = "UP")
    void brokenRegisterIsUnavailable(Mode mode) {
        try (Registers registers = registers()) {
            registers.buildings().set(mode);

            String why = switch (mode) {
                case FAULT -> "status 502";
                case SILENT -> "no answer in time";
                case GARBAGE -> "not the JSON of the contract";
                case FOREIGN -> "answers about another building";
                case UP -> "";
            };
            assertThat(buildings(registers).ask(IDENTIFIER, UUID.randomUUID()))
                    .isEqualTo(new BuildingReply.Unavailable(why));
        }
    }

    @Test
    @DisplayName("AC-21.2 Nobody at the address is no answer")
    void closedPortIsUnavailable() {
        Registers registers = registers();
        registers.close();

        assertThat(buildings(registers).ask(IDENTIFIER, UUID.randomUUID()))
                .isEqualTo(new BuildingReply.Unavailable("no connection"));
    }

    private static Registers registers() {
        return new Registers(
                ANY_PORT,
                TestEdr.TOKEN,
                List.of(),
                List.of(Building.active(IDENTIFIER, "м. Київ, вул. Прикладна, 12", 9)));
    }

    private static Buildings buildings(Registers registers) {
        return buildings(registers.address().resolve("restapi"));
    }

    private static Buildings buildings(URI url) {
        return new Buildings(new BuildingsProperties(
                url,
                Duration.ofMillis(500),
                Duration.ofMillis(1),
                new Subsystem("SEVDEIR-TEST", "GOV", "99000011", "GRANTS"),
                new Subsystem("SEVDEIR-TEST", "GOV", "99000005", "BUILDINGS"),
                "GetBuildingByIdentifier_v1"));
    }

    /** What becomes of this very answer. */
    private static BuildingReply answered(int status, String body, String identifier) throws IOException {
        HttpServer server = HttpServer.create(ANY_PORT, 0);
        server.createContext("/restapi", exchange -> {
            byte[] bytes = body.getBytes(UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        try {
            return buildings(
                            URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/restapi"))
                    .ask(identifier, UUID.randomUUID());
        } finally {
            server.stop(0);
        }
    }
}
