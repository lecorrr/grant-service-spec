package lab.grants;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import lab.registers.Building;
import lab.registers.Subject;
import org.yaml.snakeyaml.Yaml;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/** Requests as the contract wants them, to be sent as they are or to be spoiled by a test. */
final class Samples {
    static final String HEAD_LAST_NAME = "ГНАТЮК";
    static final String HEAD_FIRST_MIDDLE_NAME = "ЛЕСЯ ОСТАПІВНА";
    static final String APPROVE = "{\"outcome\": \"APPROVE\"}";
    static final String CONFIRM = "{\"outcome\": \"CONFIRM\"}";

    private static final AtomicInteger CODES = new AtomicInteger(10_000_000);
    private static final AtomicInteger BUILDINGS = new AtomicInteger();

    private Samples() {}

    /** The contract of a version of the API, as its clients read it. */
    static Map<String, Object> contract(String version) {
        try (Reader file = Files.newBufferedReader(Path.of("../analysis/api/" + version + ".openapi.yaml"))) {
            return new Yaml().load(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** An association that no other test knows. */
    static Subject association() {
        String code = Integer.toString(CODES.incrementAndGet());
        return Subject.association(code, "ОСББ «ДІМ " + code + "»", HEAD_LAST_NAME, HEAD_FIRST_MIDDLE_NAME);
    }

    /** For a building that no other test knows. With a generator, because it gets the same money by every edition. */
    static ObjectNode application(LocalDate meeting) {
        return (ObjectNode) Client.JSON.readTree("""
                {"head": {"lastName": "Гнатюк", "firstName": "Леся", "middleName": "Остапівна"},
                 "contact": {"email": "head@osbb.example.com", "phone": "+380671234567"},
                 "building": {"identifier": "990000000000000120260115%08d", "address": "м. Київ, вул. Прикладна, 12",
                    "floors": 9, "apartments": 144, "lifts": 4},
                 "equipment": [
                    {"kind": "GENERATOR", "name": "Дизельний генератор 12 кВт", "quantity": 1, "price": "185000.00"},
                    {"kind": "BATTERY", "name": "Акумулятор LiFePO4 5 кВт·год", "quantity": 3, "price": "100000.15"}],
                 "meeting": {"number": "3/2026", "heldOn": "%s"}}""".formatted(BUILDINGS.incrementAndGet(), meeting));
    }

    /** The same for version 2, where every building comes with its own equipment. */
    static ObjectNode inVersion2(ObjectNode application) {
        ObjectNode newer = application.deepCopy();
        newer.remove("building");
        newer.remove("equipment");
        addBuilding(newer.putArray("buildings"), application);
        return newer;
    }

    /** For version 2 and several buildings that no other test knows: № 1, № 2 and so on in the same street. */
    static ObjectNode application(LocalDate meeting, int buildings) {
        ObjectNode application = inVersion2(application(meeting));
        ArrayNode list = application.putArray("buildings");
        for (int number = 1; number <= buildings; number++) {
            addBuilding(list, application(meeting)).put("address", "м. Київ, вул. Прикладна, " + number);
        }
        return application;
    }

    private static ObjectNode addBuilding(ArrayNode buildings, ObjectNode application) {
        ObjectNode building = application.path("building").deepCopy().asObject();
        building.set("equipment", application.path("equipment"));
        buildings.add(building);
        return building;
    }

    /** The building of this application, as its register should know it. */
    static Building building(JsonNode application) {
        return inTheRegister(application.path("building"));
    }

    static Building inTheRegister(JsonNode building) {
        return Building.active(
                building.path("identifier").asString(),
                building.path("address").asString(),
                building.path("floors").asInt());
    }

    static JsonNode suspend(String... defects) {
        ObjectNode review = Client.JSON.createObjectNode().put("outcome", "SUSPEND");
        ArrayNode list = review.putArray("defects");
        for (String code : defects) {
            list.addObject()
                    .put("code", code)
                    .put("what", "Що не так: " + code)
                    .put("requirement", "Яку вимогу порушено: " + code)
                    .put("howToFix", "Як виправити: " + code);
        }
        return review;
    }

    static JsonNode refuse(String ground) {
        ObjectNode review = Client.JSON.createObjectNode().put("outcome", "REFUSE");
        review.putObject("refusalGround").put("code", ground).put("text", "Чому відмовляємо: " + ground);
        return review;
    }

    static JsonNode returned(String comment) {
        return Client.JSON.createObjectNode().put("outcome", "RETURN").put("comment", comment);
    }

    static JsonNode explanation(String text) {
        return Client.JSON.createObjectNode().put("text", text);
    }
}
