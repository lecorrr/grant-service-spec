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
    private static final DmnDecision EDITION = decision("programme-edition", "grant-amount");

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
        VariableMap variables = Variables.createVariables()
                .putValue(Vars.BUILDING_OUTCOME, outcome.name())
                .putValue(Vars.REGISTER_FLOORS, registerFloors)
                .putValue("floors", 9);

        assertThat(ENGINE.evaluateDecision(BUILDING_FINDINGS, variables).<String>collectEntries("finding"))
                .isEqualTo(finding == null ? List.of() : List.of(finding));
    }

    /** The day of registration, a generator, and what follows for up to five floors, up to ten and above. */
    @ParameterizedTest(name = "AC-06.1 AC-06.2 AC-20.2 AC-20.3 AC-24.1 AC-24.4 registered on {0}, a generator: {1}")
    @CsvSource({
        "2026-01-05, true,  2026-01-01, 50, 250000, 70, 600000, 900000",
        "2027-02-28, true,  2026-01-01, 50, 250000, 70, 600000, 900000",
        "2027-02-28, false, 2026-01-01, 50, 250000, 70, 600000, 900000",
        "2027-03-01, true,  2027-03-01, 50, 250000, 70, 600000, 900000",
        "2027-03-01, false, 2027-03-01, 60, 300000, 80, 700000, 1000000",
        "2031-12-31, false, 2027-03-01, 60, 300000, 80, 700000, 1000000",
    })
    void everyBuildingAndPriceHasExactlyOneAmount(
            String registeredOn,
            boolean generator,
            String edition,
            int shareOfLow,
            long capOfLow,
            int shareOfOthers,
            long capUpToTen,
            long capAboveTen) {
        for (boolean registerKnows : List.of(true, false)) {
            for (int floors = 1; floors <= 100; floors++) {
                int share = floors <= 5 ? shareOfLow : shareOfOthers;
                long cap = floors <= 5 ? capOfLow : floors <= 10 ? capUpToTen : capAboveTen;
                for (long kopecks :
                        List.of(1L, 100L, 49_999_999L, 50_000_000L, 85_714_286L, 128_571_429L, 99_999_999_999_900L)) {
                    DmnDecisionResultEntries answer = ENGINE.evaluateDecision(
                                    AMOUNT,
                                    Variables.createVariables()
                                            .putValue(Vars.REGISTERED_ON, registeredOn)
                                            .putValue(Vars.GENERATOR, generator)
                                            .putValue("floors", registerKnows ? 101 - floors : floors)
                                            .putValue(Vars.REGISTER_FLOORS, registerKnows ? floors : null)
                                            .putValue(Vars.PRICE_KOPECKS, kopecks))
                            .getSingleResult();

                    assertThat(answer.getEntryMap())
                            .as("%s floors, %s", floors, kopecks)
                            .isEqualTo(Map.of(
                                    "amountUah",
                                    Math.min(kopecks * share / 10_000, cap),
                                    "edition",
                                    edition,
                                    "sharePercent",
                                    share,
                                    "capUah",
                                    cap,
                                    "countedFloors",
                                    floors,
                                    "floorsSource",
                                    registerKnows ? "REGISTER" : "APPLICATION"));
                }
            }
        }
    }

    @ParameterizedTest(name = "AC-07.1 AC-23.5 AC-23.6 registered on {0}: up to {1}, again after an approval: {2}")
    @CsvSource({"2026-01-05, 1, false", "2027-02-28, 1, false", "2027-03-01, 10, true", "2031-12-31, 10, true"})
    void oneBuildingAndOneApprovalUntilTheNewOrder(String registeredOn, int mostBuildings, boolean again) {
        assertThat(ENGINE.evaluateDecision(
                                EDITION, Variables.createVariables().putValue(Vars.REGISTERED_ON, registeredOn))
                        .getSingleResult())
                .containsEntry("mostBuildings", mostBuildings)
                .containsEntry("againAfterApproval", again);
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
        return decision(key, key);
    }

    private static DmnDecision decision(String key, String model) {
        try (InputStream file = DecisionTablesTest.class.getResourceAsStream("/processes/" + model + ".dmn")) {
            return ENGINE.parseDecision(key, file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
