package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

public record CoachingPlanResponse(
        @Schema(
                        description = "지금 계획의 목표 칼로리(kcal). 소수 첫째 자리까지",
                        example = "1498.0",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal targetKcal,
        @Schema(
                        description = "탄수화물 비율(%). 세 비율의 합은 100",
                        example = "40.0",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal carbRatio,
        @Schema(
                        description = "단백질 비율(%)",
                        example = "35.0",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal proteinRatio,
        @Schema(
                        description = "지방 비율(%)",
                        example = "25.0",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                BigDecimal fatRatio,
        @Schema(
                        description = "이 계획이 적용되기 시작한 날(한국 시간)",
                        example = "2026-10-28",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate startedOn,
        @Schema(
                        description =
                                "프로필(건강 목표·신체 정보)이 바뀌어 목표 칼로리를 다시 계산할지 묻는 중인가. true면 홈은 안내를 띄우고,"
                                        + " 회원의 선택을 POST /api/v1/coaching-plan/me/recalc-choice로 보낸다",
                        example = "false",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean recalcPending) {

    public static CoachingPlanResponse from(CoachingPlan plan) {
        return new CoachingPlanResponse(
                plan.getTargetKcal(),
                plan.getCarbRatio(),
                plan.getProteinRatio(),
                plan.getFatRatio(),
                plan.getStartedOn(),
                plan.isRecalcPending());
    }
}
