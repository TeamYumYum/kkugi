package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

// 플랜 T1~T2. 코칭 계획은 기본 공식 결과를 그대로 담고(Q-COACH-01), 하루 목표는 그날 열린 계획 값을 복사한다(Q-COACH-03).
class CoachingPlanTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 20);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);
    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    @Test
    void createFromInput() {
        NutritionTarget expected = CALCULATOR.calculate(INPUT, TODAY);

        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        assertThat(plan.getMemberId()).isEqualTo(1L);
        assertThat(plan.getTargetKcal()).isEqualTo(expected.targetKcal());
        assertThat(plan.getCarbRatio()).isEqualTo(expected.ratio().carbPercent());
        assertThat(plan.getProteinRatio()).isEqualTo(expected.ratio().proteinPercent());
        assertThat(plan.getFatRatio()).isEqualTo(expected.ratio().fatPercent());
        assertThat(plan.getCalcInput()).isEqualTo(INPUT);
        assertThat(plan.getSource()).isEqualTo(PlanSource.FORMULA);
        assertThat(plan.getStartedOn()).isEqualTo(TODAY);
        assertThat(plan.getEndedOn()).isNull();
    }

    @Test
    void byFormulaKeepsEstimateAndBasis() {
        // 플랜 S15P31E101-497 T10. 첫 버전은 추정 상태와 근거(추천값 = 목표)를 함께 남긴다
        NutritionTarget expected = CALCULATOR.calculate(INPUT, TODAY);

        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        assertThat(plan.getEstimate()).isEqualTo(expected.estimate());
        assertThat(plan.getBasis().recommendedKcal()).isEqualTo(expected.targetKcal());
        assertThat(plan.getBasis().estimatedTdeeKcal()).isEqualTo(expected.estimate().tdeeKcal());
        assertThat(plan.getBasis().goalCheckNeeded()).isFalse();
        assertThat(plan.getBasis().holdReason()).isNull();
    }

    @Test
    void byFormulaKeepsGoalCheckWhenBmiStops() {
        // 리뷰 U2. 160cm 46kg 감량은 BMI 정지라 근거에 확인 필요가 남는다
        PlanInput thin =
                new PlanInput(
                        Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160"),
                        new BigDecimal("46"),
                        HealthGoal.LOSE,
                        ActivityLevel.MODERATE);

        CoachingPlan plan = CoachingPlan.byFormula(1L, thin, CALCULATOR, TODAY);

        assertThat(plan.getBasis().goalCheckNeeded()).isTrue();
    }

    @Test
    void openFromStartDate() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        assertThat(plan.isOpenOn(TODAY.minusDays(1))).isFalse();
        assertThat(plan.isOpenOn(TODAY)).isTrue();
        assertThat(plan.isOpenOn(TODAY.plusDays(30))).isTrue();
    }

    @Test
    void dailyGoalCopiesTargetFromPlan() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        DailyGoal goal = DailyGoal.of(plan, TODAY, TODAY);

        assertThat(goal.getMemberId()).isEqualTo(1L);
        assertThat(goal.getGoalDate()).isEqualTo(TODAY);
        assertThat(goal.getTargetKcal()).isEqualTo(plan.getTargetKcal());
    }

    @Test
    void noDailyGoalForFutureDate() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        assertThatThrownBy(() -> DailyGoal.of(plan, TODAY.plusDays(1), TODAY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    @Test
    void noDailyGoalBeforePlanStarts() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);

        assertThatThrownBy(() -> DailyGoal.of(plan, TODAY.minusDays(1), TODAY))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.NOT_FOUND);
    }

    // 플랜 S15P31E101-313 T1. 재계산 대기는 켜면 시각이 남고, 끄면 비며, 두 번 꺼도 그대로다
    @Test
    void requestRecalcAndDismiss() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);
        LocalDateTime requestedAt = TODAY.atTime(9, 30);

        plan.requestRecalc(requestedAt);
        assertThat(plan.isRecalcPending()).isTrue();
        assertThat(plan.getRecalcRequestedAt()).isEqualTo(requestedAt);

        plan.clearRecalcRequest();
        plan.clearRecalcRequest();
        assertThat(plan.isRecalcPending()).isFalse();
    }

    // 플랜 S15P31E101-313 T2. 닫은 날부터 열려 있지 않고 대기도 꺼진다. 시작일 전이나 이미 닫힌 버전은 닫지 않는다
    @Test
    void closeOnDate() {
        CoachingPlan plan = CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY);
        plan.requestRecalc(TODAY.atTime(9, 30));
        LocalDate closeOn = TODAY.plusDays(5);

        plan.close(closeOn);

        assertThat(plan.getEndedOn()).isEqualTo(closeOn);
        assertThat(plan.isOpenOn(closeOn.minusDays(1))).isTrue();
        assertThat(plan.isOpenOn(closeOn)).isFalse();
        assertThat(plan.isRecalcPending()).isFalse();
        assertThatThrownBy(() -> plan.close(closeOn.plusDays(1)))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(
                        () ->
                                CoachingPlan.byFormula(1L, INPUT, CALCULATOR, TODAY)
                                        .close(TODAY.minusDays(1)))
                .isInstanceOf(IllegalStateException.class);
    }
}
