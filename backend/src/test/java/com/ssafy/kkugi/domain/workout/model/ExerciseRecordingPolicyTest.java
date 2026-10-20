package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

class ExerciseRecordingPolicyTest {
    @ParameterizedTest
    @CsvSource({
        "WEIGHT_REPS,EXTERNAL",
        "WEIGHT_REPS,ADDITIONAL",
        "WEIGHT_REPS,ASSISTANCE",
        "REPS,NONE",
        "DURATION,NONE"
    })
    void 허용된_기록방식과_중량의미로_만들어진다(ExerciseRecordType recordType, ExerciseWeightType weightType) {
        ExerciseRecordingPolicy policy = new ExerciseRecordingPolicy(recordType, weightType);
        assertThat(policy.getRecordType()).isEqualTo(recordType);
        assertThat(policy.getWeightType()).isEqualTo(weightType);
    }

    @ParameterizedTest
    @MethodSource("missingTypes")
    void 기록방식과_중량의미가_없으면_거절한다(ExerciseRecordType recordType, ExerciseWeightType weightType) {
        assertInvalid(recordType, weightType);
    }

    static Stream<Arguments> missingTypes() {
        return Stream.of(
                Arguments.of(null, null),
                Arguments.of(null, ExerciseWeightType.NONE),
                Arguments.of(ExerciseRecordType.REPS, null));
    }

    @ParameterizedTest
    @CsvSource({
        "WEIGHT_REPS,NONE",
        "REPS,EXTERNAL",
        "REPS,ADDITIONAL",
        "REPS,ASSISTANCE",
        "DURATION,EXTERNAL",
        "DURATION,ADDITIONAL",
        "DURATION,ASSISTANCE"
    })
    void 허용하지_않는_메타데이터_조합을_거절한다(ExerciseRecordType recordType, ExerciseWeightType weightType) {
        assertInvalid(recordType, weightType);
    }

    @Test
    void 값이_같으면_같고_의미가_다르면_다르다() {
        ExerciseRecordingPolicy external =
                new ExerciseRecordingPolicy(
                        ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);
        ExerciseRecordingPolicy same =
                new ExerciseRecordingPolicy(
                        ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);
        assertThat(external).isEqualTo(same).hasSameHashCodeAs(same);
        assertThat(external)
                .isNotEqualTo(
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ADDITIONAL));
        assertThat(external)
                .isNotEqualTo(
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.ASSISTANCE));
    }

    private static void assertInvalid(
            ExerciseRecordType recordType, ExerciseWeightType weightType) {
        assertThatThrownBy(() -> new ExerciseRecordingPolicy(recordType, weightType))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}
