package lab.grants.cases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import lab.grants.cases.CaseException.UnfitDefects;
import lab.grants.cases.CaseException.UnfitDefects.Reason;
import lab.grants.cases.Review.Defect;
import lab.grants.cases.Review.DefectCode;
import lab.grants.cases.ReviewStore.Told;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class DefectCheckTest {
    private static final Submission.Building FIRST = building("1", "Прикладна, 1");
    private static final Submission.Building SECOND = building("2", "Прикладна, 2");

    @Test
    @DisplayName("AC-23.3 Every defect of a building names one that is there, and all the mistakes are told at once")
    void oneOfSeveralIsNamed() {
        DefectCheck check = new DefectCheck(List.of(FIRST, SECOND), List.of());

        assertThat(mistakes(
                        check,
                        defect(DefectCode.BUILDING, null),
                        defect(DefectCode.EQUIPMENT, "3"),
                        defect(DefectCode.HEAD, "1"),
                        defect(DefectCode.BUILDING, "1"),
                        defect(DefectCode.BUILDING, "1"),
                        defect(DefectCode.BUILDING, "2"),
                        defect(DefectCode.EQUIPMENT, "2")))
                .isEqualTo(Map.of(
                        0, Reason.BUILDING_NOT_NAMED,
                        1, Reason.BUILDING_NOT_IN_THE_APPLICATION,
                        2, Reason.NOT_ABOUT_A_BUILDING,
                        4, Reason.TWICE));
    }

    @Test
    void theOnlyBuildingGetsItsNameByItself() {
        DefectCheck check = new DefectCheck(List.of(FIRST), List.of());
        Defect unnamed = defect(DefectCode.BUILDING, null);
        Defect named = defect(DefectCode.BUILDING, "1");

        assertThat(check.check(new Review.Suspend(List.of(unnamed))).defects()).containsExactly(named);
        assertThat(check.check(new Review.Suspend(List.of(named))).defects()).containsExactly(named);
        assertThat(mistakes(check, unnamed, named)).isEqualTo(Map.of(1, Reason.TWICE));
    }

    static Stream<Arguments> toldBefore() {
        Told aboutTheFirst = new Told(DefectCode.BUILDING, "1", "Прикладна, 1");
        Told aboutNone = new Told(DefectCode.BUILDING, null, null);
        Submission.Building corrected = building("11", "Прикладна, 1");
        Submission.Building nameless = building(null, "Прикладна, 1");
        List<Submission.Building> both = List.of(FIRST, SECOND);
        return Stream.of(
                Arguments.of("the same building", aboutTheFirst, both, "1", true),
                Arguments.of("another building", aboutTheFirst, both, "2", false),
                Arguments.of("its number is corrected", aboutTheFirst, List.of(corrected, SECOND), "11", true),
                Arguments.of("its number is taken out", aboutTheFirst, List.of(nameless), null, true),
                Arguments.of("two at one address", aboutTheFirst, List.of(FIRST, corrected), "11", false),
                Arguments.of("another one in its place", aboutTheFirst, List.of(SECOND), null, false),
                Arguments.of("nobody knows which", aboutNone, both, "2", true));
    }

    @ParameterizedTest(name = "AC-09.5 {0}: told before, {4}")
    @MethodSource("toldBefore")
    void sameDefectOfTheSameBuilding(
            String name, Told told, List<Submission.Building> now, @Nullable String building, boolean repeated) {
        DefectCheck check = new DefectCheck(now, List.of(told));

        assertThat(mistakes(check, defect(DefectCode.EQUIPMENT, building), defect(DefectCode.BUILDING, building)))
                .isEqualTo(repeated ? Map.of(1, Reason.TOLD_BEFORE) : Map.of());
    }

    private static Map<Integer, Reason> mistakes(DefectCheck check, Defect... defects) {
        UnfitDefects refusal =
                catchThrowableOfType(UnfitDefects.class, () -> check.check(new Review.Suspend(List.of(defects))));
        return refusal == null ? Map.of() : refusal.reasons();
    }

    private static Defect defect(DefectCode code, @Nullable String building) {
        return new Defect(code, building, "Не те.", "Має бути те.", "Виправте.");
    }

    private static Submission.Building building(@Nullable String identifier, String address) {
        return new Submission.Building(identifier, address, 9, 144, 4, List.of());
    }
}
