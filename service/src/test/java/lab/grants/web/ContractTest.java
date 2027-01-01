package lab.grants.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;
import lab.grants.api.model.Defect;
import lab.grants.api.model.EquipmentItem;
import lab.grants.api.model.Finding;
import lab.grants.api.model.NextStep;
import lab.grants.api.model.RefusalGround;
import lab.grants.api.model.ReviewOutcome;
import lab.grants.cases.BuildingFinding;
import lab.grants.cases.Review;
import lab.grants.cases.Submission;
import lab.grants.rules.ApplicationStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * {@link Contract} and {@link V1Contract} turn words into each other by name, so a word on one side only would fail when
 * it is first used.
 */
class ContractTest {
    static Stream<Arguments> words() {
        return Stream.of(
                Arguments.of(lab.grants.api.model.ApplicationStatus.values(), ApplicationStatus.values()),
                Arguments.of(EquipmentItem.KindEnum.values(), Submission.EquipmentKind.values()),
                Arguments.of(Finding.CodeEnum.values(), lab.grants.cases.Finding.values()),
                Arguments.of(lab.grants.api.model.BuildingFinding.CodeEnum.values(), BuildingFinding.values()),
                Arguments.of(NextStep.ActorEnum.values(), lab.grants.cases.NextStep.Actor.values()),
                Arguments.of(ReviewOutcome.values(), Review.Outcome.values()),
                Arguments.of(Defect.CodeEnum.values(), Review.DefectCode.values()),
                Arguments.of(RefusalGround.CodeEnum.values(), Review.GroundCode.values()),
                // Version 1 shows a withdrawn application as a closed one.
                Arguments.of(
                        lab.grants.api.v1.model.ApplicationStatus.values(),
                        EnumSet.complementOf(EnumSet.of(ApplicationStatus.WITHDRAWN))
                                .toArray(ApplicationStatus[]::new)),
                Arguments.of(
                        lab.grants.api.v1.model.EquipmentItem.KindEnum.values(), Submission.EquipmentKind.values()),
                Arguments.of(lab.grants.api.v1.model.Finding.CodeEnum.values(), findings()),
                Arguments.of(
                        lab.grants.api.v1.model.NextStep.ActorEnum.values(), lab.grants.cases.NextStep.Actor.values()),
                Arguments.of(lab.grants.api.v1.model.ReviewOutcome.values(), Review.Outcome.values()),
                Arguments.of(lab.grants.api.v1.model.Defect.CodeEnum.values(), Review.DefectCode.values()),
                Arguments.of(lab.grants.api.v1.model.RefusalGround.CodeEnum.values(), Review.GroundCode.values()));
    }

    @ParameterizedTest
    @MethodSource("words")
    void contractAndServiceUseTheSameWords(Enum<?>[] contract, Enum<?>[] service) {
        assertThat(names(contract)).isEqualTo(names(service));
    }

    /** Version 1 has those of both registers in one list. */
    private static Enum<?>[] findings() {
        return Stream.concat(Arrays.stream(lab.grants.cases.Finding.values()), Arrays.stream(BuildingFinding.values()))
                .toArray(Enum<?>[]::new);
    }

    private static List<String> names(Enum<?>[] words) {
        return Arrays.stream(words).map(Enum::name).toList();
    }
}
