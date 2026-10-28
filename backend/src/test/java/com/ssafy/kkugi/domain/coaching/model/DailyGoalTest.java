package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.util.ReflectionTestUtils;

// 플랜 T1~T3. 섭취가 목표의 90% 이상 110% 이하이면 달성이고(Q-COACH-10), 한 번 판정하면 바꾸지 않는다(Q-COACH-11).
class DailyGoalTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);
    private static final LocalDateTime JUDGED_AT = LocalDateTime.of(2026, 10, 22, 0, 0);

    @ParameterizedTest
    @CsvSource({
        "1500.0, 1349, false",
        "1500.0, 1350, true",
        "1500.0, 1650, true",
        "1500.0, 1651, false",
        // 목표가 소수이면 경계도 소수다: 1348.65 이상, 1648.35 이하
        "1498.5, 1348, false",
        "1498.5, 1349, true",
        "1498.5, 1648, true",
        "1498.5, 1649, false"
    })
    void judgeBoundaries(String target, int intake, boolean achieved) {
        DailyGoal goal = goalWithTarget(target);

        assertThat(goal.judge(intake, JUDGED_AT)).isTrue();

        assertThat(goal.getAchieved()).isEqualTo(achieved);
        assertThat(goal.getIntakeKcal()).isEqualTo(intake);
        assertThat(goal.getJudgedAt()).isEqualTo(JUDGED_AT);
    }

    @Test
    void judgeOnlyOnce() {
        DailyGoal goal = goalWithTarget("1500.0");
        goal.judge(1500, JUDGED_AT);

        boolean judgedAgain = goal.judge(0, JUDGED_AT.plusDays(1));

        assertThat(judgedAgain).isFalse();
        assertThat(goal.getAchieved()).isTrue();
        assertThat(goal.getIntakeKcal()).isEqualTo(1500);
        assertThat(goal.getJudgedAt()).isEqualTo(JUDGED_AT);
    }

    @Test
    void noIntakeIsNotAchieved() {
        DailyGoal goal = goalWithTarget("1500.0");

        goal.judge(0, JUDGED_AT);

        assertThat(goal.getAchieved()).isFalse();
        assertThat(goal.isJudged()).isTrue();
    }

    @Test
    void notJudgedUntilJudge() {
        assertThat(goalWithTarget("1500.0").isJudged()).isFalse();
    }

    // 플랜 S15P31E101-313 T6a. 다시 계산한 날의 판정 전 목표는 새 계획 값으로 바뀌고, 판정된 목표는 그대로다(Q-COACH-11)
    @Test
    void retargetSkipsJudged() {
        DailyGoal open = goalWithTarget("1800.0");
        DailyGoal judged = goalWithTarget("1800.0");
        judged.judge(1700, JUDGED_AT);
        CoachingPlan next = planWithTarget("1600.0");

        assertThat(open.retarget(next)).isTrue();
        assertThat(judged.retarget(next)).isFalse();

        assertThat(open.getTargetKcal()).isEqualByComparingTo("1600.0");
        assertThat(judged.getTargetKcal()).isEqualByComparingTo("1800.0");
        assertThat(judged.getAchieved()).isTrue();
    }

    private static DailyGoal goalWithTarget(String targetKcal) {
        return DailyGoal.of(planWithTarget(targetKcal), DAY, DAY);
    }

    private static CoachingPlan planWithTarget(String targetKcal) {
        CoachingPlan plan =
                CoachingPlan.byFormula(
                        1L,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                HealthGoal.LOSE,
                                ActivityLevel.MODERATE),
                        new TargetCalculator(),
                        DAY);
        // 경계값을 정확히 맞추려고 계획의 목표 칼로리를 테스트 값으로 바꾼다
        ReflectionTestUtils.setField(plan, "targetKcal", new BigDecimal(targetKcal));
        return plan;
    }
}
