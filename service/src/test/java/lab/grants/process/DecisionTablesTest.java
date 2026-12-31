package lab.grants.process;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lab.grants.cases.BuildingOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.operaton.bpm.dmn.engine.DmnDecision;
import org.operaton.bpm.dmn.engine.DmnDecisionResult;
import org.operaton.bpm.dmn.engine.DmnDecisionResultEntries;
import org.operaton.bpm.dmn.engine.DmnEngine;
import org.operaton.bpm.dmn.engine.DmnEngineConfiguration;
import org.operaton.bpm.engine.variable.VariableMap;
import org.operaton.bpm.engine.variable.Variables;

/** The analyst's tables, run without the process around them, for every combination that can come. */
class DecisionTablesTest {
    private static final DmnEngine ENGINE =
            DmnEngineConfiguration.createDefaultDmnEngineConfiguration().buildEngine();
    private static final DmnDecision FINDINGS = decision("registry-findings");
    private static final DmnDecision BUILDING_FINDINGS = decision("building-findings");
    private static final DmnDecision AMOUNT = decision("grant-amount");

    @ParameterizedTest(name = "AC-03.3 AC-03.4 AC-03.5 AC-03.6 state {0}")
    @ValueSource(ints = {-1, 0, 1, 2, 3, 4, 5, 6, 7, 99})
    void everyDifferenceIsAFindingOfItsOwn(int state) {
        for (String form : List.of("855", "240", "")) {
            for (boolean headMatches : List.of(true, false)) {
                List<String> expected = new ArrayList<>();
                if (state != 1) {
                    expected.add("NOT_ACTIVE");
                }
                if (!form.equals("855")) {
                    expected.add("OTHER_LEGAL_FORM");
                }
                if (!headMatches) {
                    expected.add("OTHER_HEAD");
                }

                assertThat(findings(true, state, form, headMatches))
                        .as("%s %s %s", state, form, headMatches)
                        .containsExactlyInAnyOrderElementsOf(expected);
            }
        }
    }

    @Test
    @DisplayName("AC-03.2 Of a code that is not in the register nothing else is known, and nothing else is said")
    void unknownCodeIsTheOnlyFinding() {
        assertThat(findings(false, null, null, null)).containsExactly("NOT_FOUND");
    }

    @ParameterizedTest(name = "{3} {0}, {1} floors in the register, 9 in the application: {2}")
    @CsvSource({
        "NOT_ASKED, , FLOORS_NOT_CONFIRMED, AC-20.3",
        "SILENT, , FLOORS_NOT_CONFIRMED, AC-21.1",
        "FOUND, , FLOORS_NOT_CONFIRMED, AC-20.3",
        "FOUND, 9, , AC-20.2",
        "FOUND, 8, OTHER_FLOORS, AC-20.2",
        "FOUND, 10, OTHER_FLOORS, AC-20.2",
        "NOT_FOUND, , BUILDING_NOT_FOUND, AC-20.4",
        "CANCELLED, , BUILDING_CANCELLED, AC-20.4",
    })
    void aBuildingHasAtMostOneFinding(
            BuildingOutcome outcome, Integer registerFloors, String finding, String criterion) {
        VariableMap variables = Vars.buildingAnswer(outcome, registerFloors).putValue("floors", 9);

        assertThat(ENGINE.evaluateDecision(BUILDING_FINDINGS, variables).<String>collectEntries("finding"))
                .isEqualTo(finding == null ? List.of() : List.of(finding));
    }

    @ParameterizedTest(name = "AC-06.1 AC-06.2 AC-20.2 AC-20.3 the register names its floors: {0}")
    @ValueSource(booleans = {true, false})
    void everyBuildingAndPriceHasExactlyOneAmount(boolean registerKnows) {
        for (int floors = 1; floors <= 100; floors++) {
            for (long kopecks :
                    List.of(1L, 100L, 49_999_999L, 50_000_000L, 85_714_286L, 128_571_429L, 99_999_999_999_900L)) {
                DmnDecisionResultEntries answer = ENGINE.evaluateDecision(
                                AMOUNT,
                                Variables.createVariables()
                                        .putValue("floors", registerKnows ? 101 - floors : floors)
                                        .putValue(Vars.REGISTER_FLOORS, registerKnows ? floors : null)
                                        .putValue("priceKopecks", kopecks))
                        .getSingleResult();
                long share = floors <= 5 ? 50 : 70;
                long cap = floors <= 5 ? 250_000 : floors <= 10 ? 600_000 : 900_000;

                assertThat(answer.getEntryMap())
                        .as("%s floors, %s", floors, kopecks)
                        .isEqualTo(Map.of(
                                "amountUah",
                                Math.min(kopecks * share / 10_000, cap),
                                "sharePercent",
                                (int) share,
                                "capUah",
                                cap,
                                "countedFloors",
                                floors,
                                "floorsSource",
                                registerKnows ? "REGISTER" : "APPLICATION"));
            }
        }
    }

    private static List<String> findings(boolean found, Integer state, String form, Boolean headMatches) {
        DmnDecisionResult result = ENGINE.evaluateDecision(
                FINDINGS,
                Variables.createVariables()
                        .putValue(Vars.FOUND, found)
                        .putValue(Vars.STATE, state)
                        .putValue(Vars.LEGAL_FORM_CODE, form)
                        .putValue(Vars.HEAD_MATCHES, headMatches));
        return result.collectEntries("finding");
    }

    private static DmnDecision decision(String key) {
        try (InputStream file = DecisionTablesTest.class.getResourceAsStream("/processes/" + key + ".dmn")) {
            return ENGINE.parseDecision(key, file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
