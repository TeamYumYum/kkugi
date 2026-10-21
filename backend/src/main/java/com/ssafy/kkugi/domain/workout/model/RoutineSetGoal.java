package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
        boolean valid =
                switch (policy.getRecordType()) {
                    case WEIGHT_REPS ->
                            weightKg != null && inRange(reps, 1, 999) && durationSeconds == null;
                    case REPS ->
                            weightKg == null && inRange(reps, 1, 999) && durationSeconds == null;
                    case DURATION ->
                            weightKg == null && reps == null && inRange(durationSeconds, 1, 86400);
                };
        if (!valid) {
            throw invalid();
        }
        if (weightKg != null) {
            if (weightKg.signum() < 0
                    || weightKg.compareTo(new BigDecimal("1000")) > 0
                    || weightKg.stripTrailingZeros().scale() > 2) {
                throw invalid();
            }
            weightKg = weightKg.setScale(2, RoundingMode.UNNECESSARY);
        }
        RoutineSetGoal goal = new RoutineSetGoal();
        goal.targetWeightKg = weightKg;
        goal.targetReps = reps;
        goal.targetDurationSeconds = durationSeconds;
        return goal;
    }

    private static boolean inRange(Integer value, int min, int max) {
        return value != null && value >= min && value <= max;
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID);
    }
}
