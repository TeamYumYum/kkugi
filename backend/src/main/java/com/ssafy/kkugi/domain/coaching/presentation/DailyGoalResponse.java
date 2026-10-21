package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

public record DailyGoalResponse(
        @Schema(
                        description = "하루 목표 날짜",
                        example = "2026-10-20",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate goalDate,
        @Schema(
                        description = "그날 목표 칼로리(kcal). 소수 첫째 자리까지",
                        example = "1650.5",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal targetKcal) {

    public static DailyGoalResponse from(DailyGoal goal) {
        return new DailyGoalResponse(goal.getGoalDate(), goal.getTargetKcal());
    }
}
