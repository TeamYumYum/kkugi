package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.coaching.application.DailyGoalService;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjustmentService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutGoalService;
import com.ssafy.kkugi.domain.coaching.application.WeightRecordService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.member.application.ProfileUpdateCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class CoachingInvariantIT extends World {
    @Autowired CoachingPlanService plans;
    @Autowired PlanAdjustmentService adjustments;
    @Autowired DailyGoalService dailyGoals;
    @Autowired WeeklyWorkoutGoalService weeklyGoals;
    @Autowired WeightRecordService weights;
    @Autowired MemberProfileService profiles;
    @Autowired MemberWithdrawer withdrawer;

    private Action manual(int target) {
        return act("직접 수정 " + target, () -> plans.changeTarget(A, target));
    }

    private Action recalc() {
        return act("다시 계산", () -> plans.choose(A, true));
    }

    private Action keep() {
        return act("그대로 유지", () -> plans.choose(A, false));
    }

    private Action weekly() {
        return act("주간 재조정", () -> adjustments.adjustWeekly(A));
    }

    private Action readGoal() {
        return act("오늘 목표 조회", () -> dailyGoals.find(A, today()));
    }

    private Action profile(HealthGoal goal) {
        return act(
                "프로필 수정 " + goal,
                () ->
                        profiles.updateProfile(
                                A,
                                new ProfileUpdateCommand(
                                        "회원1",
                                        goal,
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        ActivityLevel.MODERATE)));
    }

    private Action judge() {
        return act("하루 판정", () -> dailyJudgments.judgeUnjudgedDays());
    }

    private Action withdraw() {
        return act("탈퇴", () -> withdrawer.withdraw(A));
    }

    /** 어제 하루만 판정하지 않은 상태. */
    private void yesterdayOpen() {
        onboarded(A);
        jdbc.update("delete from daily_goal where goal_date = ?", today().minusDays(1));
        jdbc.update("delete from growth_daily_judgment where goal_date = ?", today().minusDays(1));
    }

    /** C20. 직접 고친 계획을 계산 결과가 닫았다면, 계산은 그 계획이 커밋된 뒤에 시작했어야 한다. */
    private Extra manualKept() {
        return (ops, sql) -> {
            boolean replaced =
                    !jdbc.queryForList(
                                    "select 1 from program m join program w on w.member_id = m.member_id and"
                                            + " w.id > m.id where m.source = 'MANUAL' and m.ended_on is not"
                                            + " null and w.source <> 'MANUAL'")
                            .isEmpty();
            int edited = -1;
            int calculated = -1;
            for (int i = 0; i < sql.size(); i++) {
                if (sql.get(i).startsWith("직접 수정") && sql.get(i).endsWith("커밋 직후")) {
                    edited = i;
                }
                if (sql.get(i).endsWith("계산 서버 호출") && calculated < 0) {
                    calculated = i;
                }
            }
            return replaced && calculated >= 0 && edited > calculated
                    ? List.of("C20 직접 수정을 덮었다")
                    : List.of();
        };
    }

    @Test
    void manualTwice() {
        onboarded(A);
        explore("직접 수정 1500 × 직접 수정 1700", manual(1500), manual(1700));
        explore("직접 수정 1500 × 같은 수정", manual(1500), manual(1500));
    }

    @Test
    void manualAgainstRecalc() {
        onboarded(A);
        explore("직접 수정 × 다시 계산", manual(1500), recalc(), manualKept());
    }

    @Test
    void manualAgainstWeekly() {
        onboarded(A);
        explore("직접 수정 × 주간 재조정", manual(1500), weekly(), manualKept());
    }

    @Test
    void recalcTwice() {
        onboarded(A);
        explore("다시 계산 × 다시 계산", recalc(), recalc());
    }

    @Test
    void weeklyTwice() {
        onboarded(A);
        explore("주간 재조정 × 주간 재조정", weekly(), weekly());
    }

    @Test
    void recalcAgainstWeekly() {
        onboarded(A);
        explore("다시 계산 × 주간 재조정", recalc(), weekly());
    }

    @Test
    void profileAgainstPlans() {
        onboarded(A);
        explore("프로필 수정 × 다시 계산", profile(HealthGoal.MAINTAIN), recalc());
    }

    @Test
    void profileAgainstWeekly() {
        onboarded(A);
        explore("프로필 수정 × 주간 재조정", profile(HealthGoal.MAINTAIN), weekly());
    }

    @Test
    void profileAgainstKeep() {
        onboarded(A);
        explore("프로필 수정 × 직접 수정", profile(HealthGoal.MAINTAIN), manual(1500));
        explore("프로필 수정 × 프로필 수정", profile(HealthGoal.MAINTAIN), profile(HealthGoal.GAIN));
    }

    @Test
    void profileThenChoices() {
        onboarded(A);
        jdbc.update("update member_profile set health_goal = 'MAINTAIN' where member_id = ?", A);
        jdbc.update("update program set recalc_requested_at = now(6)");
        explore("재계산 대기: 다시 계산 × 프로필 수정", recalc(), profile(HealthGoal.GAIN));
    }

    @Test
    void readGoalAgainstChanges() {
        onboarded(A);
        explore("오늘 목표 첫 조회 × 직접 수정", readGoal(), manual(1500));
        explore("오늘 목표 첫 조회 × 첫 조회", readGoal(), readGoal());
    }

    @Test
    void readGoalAgainstCalculations() {
        onboarded(A);
        explore("오늘 목표 첫 조회 × 다시 계산", readGoal(), recalc());
        explore("오늘 목표 첫 조회 × 주간 재조정", readGoal(), weekly());
    }

    @Test
    void judgeTwice() {
        yesterdayOpen();
        explore("하루 판정 × 하루 판정", judge(), judge());
    }

    @Test
    void judgeAgainstManual() {
        yesterdayOpen();
        explore("하루 판정 × 직접 수정", judge(), manual(1500));
    }

    @Test
    void weeklyGoals() {
        onboarded(A);
        explore(
                "첫 주간 운동 목표 3회 × 5회",
                act("3회", () -> weeklyGoals.set(A, 3)),
                act("5회", () -> weeklyGoals.set(A, 5)));
        weeklyGoals.set(A, 3);
        explore(
                "주간 운동 목표 변경 4회 × 5회",
                act("4회", () -> weeklyGoals.set(A, 4)),
                act("5회", () -> weeklyGoals.set(A, 5)));
    }

    @Test
    void weightRecords() {
        onboarded(A);
        explore(
                "체중 60 × 같은 날 체중 61",
                act("60", () -> weights.record(A, today(), new BigDecimal("60"))),
                act("61", () -> weights.record(A, today(), new BigDecimal("61"))));
        explore(
                "체중 기록 × 다시 계산",
                act("61", () -> weights.record(A, today(), new BigDecimal("61"))),
                recalc());
    }

    @Test
    void withdrawal() {
        onboarded(A);
        explore("직접 수정 × 탈퇴", manual(1500), withdraw());
        explore("오늘 목표 첫 조회 × 탈퇴", readGoal(), withdraw());
        explore(
                "체중 기록 × 탈퇴",
                act("61", () -> weights.record(A, today(), new BigDecimal("61"))),
                withdraw());
    }

    @Test
    void withdrawalAgainstCalculations() {
        onboarded(A);
        explore("다시 계산 × 탈퇴", recalc(), withdraw());
        explore("주간 재조정 × 탈퇴", weekly(), withdraw());
        explore("첫 주간 운동 목표 × 탈퇴", act("3회", () -> weeklyGoals.set(A, 3)), withdraw());
    }

    @Test
    void withdrawalAgainstJudgment() {
        yesterdayOpen();
        explore("하루 판정 × 탈퇴", judge(), withdraw());
    }
}
