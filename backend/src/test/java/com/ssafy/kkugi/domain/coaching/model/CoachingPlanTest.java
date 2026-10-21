package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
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
}
