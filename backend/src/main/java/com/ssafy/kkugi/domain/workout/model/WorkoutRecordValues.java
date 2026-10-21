package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.math.RoundingMode;

public record WorkoutRecordValues(BigDecimal weightKg, Integer reps, Integer durationSeconds) {
    public WorkoutRecordValues {
        if (weightKg != null) {
            require(
                    weightKg.signum() >= 0 && weightKg.compareTo(new BigDecimal("1000")) <= 0,
                    "중량은 0-1,000kg이어야 한다");
            try {
                weightKg = weightKg.setScale(2, RoundingMode.UNNECESSARY);
            } catch (ArithmeticException e) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "중량은 소수 둘째 자리까지다");
            }
        }
        require(reps == null || (reps >= 1 && reps <= 999), "횟수는 1-999회여야 한다");
        require(
                durationSeconds == null || (durationSeconds >= 1 && durationSeconds <= 86400),
                "수행 시간은 1-86,400초여야 한다");
    }

    public void validate(ExerciseRecordingPolicy policy) {
        boolean valid =
                switch (policy.getRecordType()) {
                    case WEIGHT_REPS -> weightKg != null && reps != null && durationSeconds == null;
                    case REPS -> weightKg == null && reps != null && durationSeconds == null;
                    case DURATION -> weightKg == null && reps == null && durationSeconds != null;
                };
        require(valid, "기록 방식과 수치 조합이 맞지 않는다");
    }

    static void require(boolean valid, String message) {
        if (!valid) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, message);
        }
    }
}
