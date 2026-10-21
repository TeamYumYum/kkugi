package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.global.error.BusinessException;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class WorkoutRecordValuesTest {
    @Test
    void acceptsRecordingTypesAndWeightMeanings() {
        for (var type :
                new ExerciseWeightType[] {
                    ExerciseWeightType.EXTERNAL,
                    ExerciseWeightType.ADDITIONAL,
                    ExerciseWeightType.ASSISTANCE
                }) {
            var policy = new ExerciseRecordingPolicy(ExerciseRecordType.WEIGHT_REPS, type);
            new WorkoutRecordValues(new BigDecimal("0"), 1, null).validate(policy);
            new WorkoutRecordValues(new BigDecimal("1000.00"), 999, null).validate(policy);
        }
        new WorkoutRecordValues(null, 1, null)
                .validate(
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.REPS, ExerciseWeightType.NONE));
        new WorkoutRecordValues(null, 999, null)
                .validate(
                        new ExerciseRecordingPolicy(
                                ExerciseRecordType.REPS, ExerciseWeightType.NONE));
        for (int seconds : new int[] {1, 86400}) {
            new WorkoutRecordValues(null, null, seconds)
                    .validate(
                            new ExerciseRecordingPolicy(
                                    ExerciseRecordType.DURATION, ExerciseWeightType.NONE));
        }
        assertThat(new WorkoutRecordValues(new BigDecimal("60"), 8, null))
                .isEqualTo(new WorkoutRecordValues(new BigDecimal("60.00"), 8, null));
    }

    @Test
    void rejectsInvalidCombinationsAndBounds() {
        for (String weight : new String[] {"-0.01", "1000.01", "0.001"}) {
            assertThatThrownBy(() -> new WorkoutRecordValues(new BigDecimal(weight), 8, null))
                    .isInstanceOf(BusinessException.class);
        }
        for (int reps : new int[] {0, 1000}) {
            assertThatThrownBy(() -> new WorkoutRecordValues(null, reps, null))
                    .isInstanceOf(BusinessException.class);
        }
        for (int seconds : new int[] {0, 86401}) {
            assertThatThrownBy(() -> new WorkoutRecordValues(null, null, seconds))
                    .isInstanceOf(BusinessException.class);
        }
        var repsPolicy =
                new ExerciseRecordingPolicy(ExerciseRecordType.REPS, ExerciseWeightType.NONE);
        assertThatThrownBy(
                        () -> new WorkoutRecordValues(BigDecimal.ONE, 8, null).validate(repsPolicy))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> new WorkoutRecordValues(null, null, 30).validate(repsPolicy))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                        () ->
                                new WorkoutRecordValues(null, 8, 30)
                                        .validate(
                                                new ExerciseRecordingPolicy(
                                                        ExerciseRecordType.DURATION,
                                                        ExerciseWeightType.NONE)))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(
                        () ->
                                new WorkoutRecordValues(null, 8, null)
                                        .validate(
                                                new ExerciseRecordingPolicy(
                                                        ExerciseRecordType.WEIGHT_REPS,
                                                        ExerciseWeightType.EXTERNAL)))
                .isInstanceOf(BusinessException.class);
    }
}
