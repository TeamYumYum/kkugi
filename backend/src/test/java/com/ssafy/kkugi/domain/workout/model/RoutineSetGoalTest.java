package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RoutineSetGoalTest {
    private static final ExerciseRecordingPolicy WEIGHT =
            new ExerciseRecordingPolicy(
                    ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);

    @Test
    void acceptsRequiredFieldsByRecordType() {
        for (ExerciseWeightType type :
                new ExerciseWeightType[] {
                    ExerciseWeightType.EXTERNAL,
                    ExerciseWeightType.ADDITIONAL,
                    ExerciseWeightType.ASSISTANCE
                }) {
            var goal =
                    RoutineSetGoal.of(
                            new ExerciseRecordingPolicy(ExerciseRecordType.WEIGHT_REPS, type),
                            new BigDecimal("20"),
                            8,
                            null);
            assertThat(goal.getTargetWeightKg()).isEqualByComparingTo("20");
            assertThat(goal.getTargetReps()).isEqualTo(8);
            assertThat(goal.getTargetDurationSeconds()).isNull();
        }
        assertThat(
                        RoutineSetGoal.of(policy(ExerciseRecordType.REPS), null, 12, null)
                                .getTargetReps())
                .isEqualTo(12);
        assertThat(
                        RoutineSetGoal.of(policy(ExerciseRecordType.DURATION), null, null, 30)
                                .getTargetDurationSeconds())
                .isEqualTo(30);
    }

    @Test
    void rejectsMissingOrExtraneousFields() {
        invalid(() -> RoutineSetGoal.of(null, null, 8, null));
        invalid(() -> RoutineSetGoal.of(WEIGHT, null, 8, null));
        invalid(() -> RoutineSetGoal.of(WEIGHT, BigDecimal.ZERO, null, null));
        invalid(() -> RoutineSetGoal.of(WEIGHT, BigDecimal.ZERO, 8, 0));
        invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.REPS), BigDecimal.ZERO, 8, null));
        invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.REPS), null, null, null));
        invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.REPS), null, 8, 1));
        invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.DURATION), null, null, null));
        invalid(
                () ->
                        RoutineSetGoal.of(
                                policy(ExerciseRecordType.DURATION), BigDecimal.ZERO, null, 1));
        invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.DURATION), null, 1, 1));
    }

    @ParameterizedTest
    @CsvSource({"-0.01,false", "0,true", "1000,true", "1000.01,false", "1.231,false", "1.230,true"})
    void checksWeightBoundsAndPrecision(String weight, boolean valid) {
        if (valid) {
            var goal = RoutineSetGoal.of(WEIGHT, new BigDecimal(weight), 1, null);
            assertThat(goal.getTargetWeightKg()).isEqualByComparingTo(weight);
            assertThat(goal.getTargetWeightKg().scale()).isEqualTo(2);
        } else {
            invalid(() -> RoutineSetGoal.of(WEIGHT, new BigDecimal(weight), 1, null));
        }
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true", "999,true", "1000,false"})
    void checksRepsBounds(int reps, boolean valid) {
        if (valid) {
            assertThat(
                            RoutineSetGoal.of(policy(ExerciseRecordType.REPS), null, reps, null)
                                    .getTargetReps())
                    .isEqualTo(reps);
        } else {
            invalid(() -> RoutineSetGoal.of(policy(ExerciseRecordType.REPS), null, reps, null));
        }
    }

    @ParameterizedTest
    @CsvSource({"0,false", "1,true", "86400,true", "86401,false"})
    void checksDurationBounds(int seconds, boolean valid) {
        if (valid) {
            assertThat(
                            RoutineSetGoal.of(
                                            policy(ExerciseRecordType.DURATION),
                                            null,
                                            null,
                                            seconds)
                                    .getTargetDurationSeconds())
                    .isEqualTo(seconds);
        } else {
            invalid(
                    () ->
                            RoutineSetGoal.of(
                                    policy(ExerciseRecordType.DURATION), null, null, seconds));
        }
    }

    private static ExerciseRecordingPolicy policy(ExerciseRecordType type) {
        return new ExerciseRecordingPolicy(type, ExerciseWeightType.NONE);
    }

    private static void invalid(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }
}
