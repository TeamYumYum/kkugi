package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 루틴 세트의 불변 목표. 수행값과 분리하며 D27의 입력 범위를 반올림 없이 검증한다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoutineSetGoal {
    @Column(name = "target_weight_kg", precision = 8, scale = 2)
    private BigDecimal targetWeightKg;

    @Column(name = "target_reps")
    private Integer targetReps;

    @Column(name = "target_duration_seconds")
    private Integer targetDurationSeconds;

    public static RoutineSetGoal of(
            ExerciseRecordingPolicy policy,
            BigDecimal weightKg,
            Integer reps,
            Integer durationSeconds) {
        if (policy == null || policy.getRecordType() == null || policy.getWeightType() == null) {
            throw invalid();
        }
        WorkoutRecordValues values;
        try {
            values = new WorkoutRecordValues(weightKg, reps, durationSeconds);
            values.validate(policy);
        } catch (BusinessException e) {
            throw invalid();
        }
        RoutineSetGoal goal = new RoutineSetGoal();
        goal.targetWeightKg = values.weightKg();
        goal.targetReps = values.reps();
        goal.targetDurationSeconds = values.durationSeconds();
        return goal;
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }
}
