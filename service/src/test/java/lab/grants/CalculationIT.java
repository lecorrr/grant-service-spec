package lab.grants;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.stream.Stream;
import lab.registers.Building;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

class CalculationIT extends FullService {
    /** The first three are the examples of RULE-04. */
    @ParameterizedTest(name = "AC-06.1 AC-06.2 {0} floors, {1}: {2} % up to {3} gives {4}")
    @CsvSource({
        "9,  485000.55,  70, 600000.00, 339500.00",
        "5,  640000.00,  50, 250000.00, 250000.00",
        "16, 1285714.29, 70, 900000.00, 900000.00",
        "1,  499999.99,  50, 250000.00, 249999.00",
        "5,  500000.00,  50, 250000.00, 250000.00",
        "6,  500000.00,  70, 600000.00, 350000.00",
        "10, 857142.85,  70, 600000.00, 599999.00",
        "10, 857142.86,  70, 600000.00, 600000.00",
        "11, 857142.86,  70, 900000.00, 600000.00",
        "60, 9999999.99, 70, 900000.00, 900000.00",
        "9,  0.01,       70, 600000.00, 0.00",
    })
    void amountIsAShareUpToACap(int floors, String price, int share, String cap, String amount) {
        ObjectNode application = Samples.application(today());
        application.withObject("/building").put("floors", floors);
        ArrayNode equipment = application.withArray("/equipment");
        equipment.remove(1);
        ((ObjectNode) equipment.get(0)).put("price", price);

        Filed filed = file(Samples.association(), application);
        awaitStatus(filed, "IN_REVIEW");

        JsonNode calculation = caseFile(filed).path("calculation");
        assertThat(calculation.path("price").asString()).isEqualTo(price);
        assertThat(calculation.path("sharePercent").asInt()).isEqualTo(share);
        assertThat(calculation.path("cap").asString()).isEqualTo(cap);
        assertThat(calculation.path("amount").asString()).isEqualTo(amount);
    }

    static Stream<Arguments> buildings() {
        ObjectNode application = Samples.application(LocalDate.EPOCH);
        Building five = Samples.building(application).withFloors(5);
        return Stream.of(
                Arguments.of("AC-20.2 The register knows better", application, five, 5, "REGISTER", "250000.00"),
                Arguments.of(
                        "AC-20.3 The register names no floors",
                        application,
                        five.withoutFloors(),
                        9,
                        "APPLICATION",
                        "600000.00"),
                Arguments.of(
                        "AC-20.4 The building of the register is there no more",
                        application,
                        five.cancelled(),
                        9,
                        "APPLICATION",
                        "600000.00"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("buildings")
    void floorsOfTheRegisterDecide(
            String name, ObjectNode application, Building building, int floors, String source, String cap) {
        Filed filed = file(Samples.association(), application, building);
        awaitStatus(filed, "IN_REVIEW");

        JsonNode calculation = caseFile(filed).path("calculation");
        assertThat(calculation.path("floors").asInt()).isEqualTo(floors);
        assertThat(calculation.path("floorsSource").asString()).isEqualTo(source);
        assertThat(calculation.path("cap").asString()).isEqualTo(cap);
    }
}
