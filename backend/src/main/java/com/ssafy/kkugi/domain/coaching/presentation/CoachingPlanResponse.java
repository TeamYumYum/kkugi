package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.ManualRange;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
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
                boolean recalcPending,
        @Schema(
                        description =
                                "추천 목표 칼로리(kcal). 회원이 직접 고친 계획이면 회원 값과 다를 수 있다. 직접 수정 범위의 기준이다",
                        nullable = true,
                        example = "1600.0")
                BigDecimal recommendedKcal,
        @Schema(
                        description = "회원이 직접 정한 목표인가. true면 주간 재조정이 목표를 바꾸지 않고 추천값과 근거만 새로 남긴다",
                        nullable = true,
                        example = "false")
                Boolean manualTarget,
        @Schema(
                        description =
                                "회원이 목표를 직접 고칠 수 있는 범위. PUT /api/v1/coaching-plan/me/target이 이 범위로 검사한다",
                        nullable = true)
                ManualRangeResponse manualRange,
        @Schema(description = "조정 근거. 홈에서 목표 숫자를 누르면 보인다. 근거를 남기기 전에 만든 옛 계획이면 없다", nullable = true)
                BasisResponse basis) {

    /** 직접 수정 범위. 양 끝을 포함한다. */
    public record ManualRangeResponse(
            @Schema(description = "저장할 수 있는 가장 작은 목표(kcal)", example = "1280") int minKcal,
            @Schema(description = "저장할 수 있는 가장 큰 목표(kcal)", example = "1920") int maxKcal) {}

    /** 목표를 바꾸지 않은 이유(계산 서버 {@code holdReason}). */
    public enum HoldReason {
        NOT_ENOUGH_RECORDS,
        IMPLAUSIBLE_RECORDS;

        /** 모르는 값은 없음으로 본다. 계산 서버가 사유를 더해도 조회가 실패하지 않게 한다. */
        static HoldReason from(String value) {
            for (HoldReason reason : values()) {
                if (reason.name().equals(value)) {
                    return reason;
                }
            }
            return null;
        }
    }

    /** 조정 근거(모델 문서 1.2). 첫 목표는 기록 관련 값이 비어 있다. */
    public record BasisResponse(
            @Schema(
                            description = "지난 14일 중 식사를 기록한 날의 평균 섭취(kcal). 첫 목표는 없다",
                            nullable = true,
                            example = "1950")
                    Integer avgIntakeKcal,
            @Schema(description = "지난 14일 중 식사를 기록한 날 수. 첫 목표는 없다", nullable = true, example = "12")
                    Integer loggedDays,
            @Schema(description = "지난 14일의 체중 기록 수. 첫 목표는 없다", nullable = true, example = "7")
                    Integer weighIns,
            @Schema(
                            description = "체중 변화 속도(kg/주). 첫 목표이거나 계산하지 못했으면 없다",
                            nullable = true,
                            example = "-0.1")
                    Double weightKgPerWeek,
            @Schema(description = "추정 소모 칼로리(kcal/일)", example = "2100.0") double estimatedTdeeKcal,
            @Schema(
                            description =
                                    "목표를 바꾸지 않은 이유. NOT_ENOUGH_RECORDS 기록 부족, IMPLAUSIBLE_RECORDS 기록 이상. 조정했으면 없다",
                            nullable = true,
                            example = "NOT_ENOUGH_RECORDS")
                    HoldReason holdReason,
            @Schema(description = "BMI 경계 때문에 유지 속도로 계산했다. 폰은 건강 목표를 바꿀지 묻는다", example = "false")
                    boolean goalCheckNeeded) {}

    public static CoachingPlanResponse from(CoachingPlan plan) {
        ManualRange range = plan.manualRange();
        AdjustmentBasis b = plan.getBasis();
        return new CoachingPlanResponse(
                plan.getTargetKcal(),
                plan.getCarbRatio(),
                plan.getProteinRatio(),
                plan.getFatRatio(),
                plan.getStartedOn(),
                plan.isRecalcPending(),
                plan.recommendedKcal(),
                plan.getSource() == PlanSource.MANUAL,
                new ManualRangeResponse(range.minKcal(), range.maxKcal()),
                b == null
                        ? null
                        : new BasisResponse(
                                b.avgIntakeKcal(),
                                b.loggedDays(),
                                b.weighIns(),
                                b.weightKgPerWeek(),
                                b.estimatedTdeeKcal(),
                                HoldReason.from(b.holdReason()),
                                b.goalCheckNeeded()));
    }
}
