package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.workout.application.WeeklyWorkoutActivity;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-279 T1~T6. 이번 주 진행은 조회할 때 판정과 같은 계산으로 다시 센다. 판정 행의 counted_count는 쓰지 않는다.
// 이번 주는 W1(2026-10-19 월요일)로 고정한다. 운동 기록은 대역이며, 기록 자체의 회원·주 거르기는 Workout 조회 테스트가 본다.
class WeeklyWorkoutGoalProgressTest extends WeeklyWorkoutJudgmentTestSupport {

    private static final LocalDateTime MON = W1.atTime(9, 0);
    private static final LocalDateTime TUE = W1.plusDays(1).atTime(9, 0);
    private static final LocalDateTime WED = W1.plusDays(2).atTime(9, 0);
    private static final LocalDateTime THU = W1.plusDays(3).atTime(9, 0);

    @BeforeEach
    void thisWeekIsW1() {
        given(today.weekStart()).willReturn(W1);
    }

    /** W1의 목표는 3회다(첫 주는 그 전 주). */
    private void targetThreeOnW1() {
        goalFrom(MEMBER, W1.minusWeeks(1), 3);
    }

    @Test
    void inProgress() {
        targetThreeOnW1();
        // 화요일 운동은 3세트 중 1세트만 완료해 40% 미만이라 세지 않는다
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(
                        List.of(
                                activity(1, MON, MON),
                                new WeeklyWorkoutActivity(2L, TUE, TUE, 3, 1),
                                activity(3, WED, WED)));

        WeeklyWorkoutGoalView view = goalService.get(MEMBER);

        assertThat(view.progress()).isEqualTo(new WeeklyWorkoutProgress(2, false));
    }

    @Test
    void achievedAfterJudgment() {
        targetThreeOnW1();
        workoutsIn(MEMBER, W1, MON, TUE, WED);
        service.judgeAfterWorkout(MEMBER, WED);
        workoutsIn(MEMBER, W1, MON, TUE, WED, THU);

        WeeklyWorkoutGoalView view = goalService.get(MEMBER);

        // 판정 행은 판정 때 센 3 그대로이고, 화면 값은 지금 기록으로 센 4다
        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(j -> assertThat(j.getCountedCount()).isEqualTo(3));
        assertThat(view.progress()).isEqualTo(new WeeklyWorkoutProgress(4, true));
    }

    @Test
    void firstWeekCountsWholeWeek() {
        workoutsIn(MEMBER, W1, MON);

        WeeklyWorkoutGoalView view = goalService.set(MEMBER, 3);

        assertThat(view.thisWeek().firstWeek()).isTrue();
        assertThat(view.progress()).isEqualTo(new WeeklyWorkoutProgress(1, true));
    }

    @Test
    void notConfigured() {
        workoutsIn(MEMBER, W1, MON, TUE);

        assertThat(goalService.get(MEMBER).progress()).isNull();
    }

    @Test
    void ownRecordsOnly() {
        targetThreeOnW1();
        workoutsIn(OTHER, W1, MON, TUE, WED);

        assertThat(goalService.get(MEMBER).progress())
                .isEqualTo(new WeeklyWorkoutProgress(0, false));
    }

    // 리뷰 R1 F1·R2 F1. 운동 기록 조회가 실패해도 목표 저장과 응답은 성공하고 진행만 비운다
    @Test
    void workoutQueryFailureKeepsGoal() {
        given(workouts.weeklyActivities(MEMBER, W1)).willThrow(new IllegalStateException("DB 오류"));

        WeeklyWorkoutGoalView view = goalService.set(MEMBER, 3);

        assertThat(view.configured()).isTrue();
        assertThat(view.thisWeek().targetCount()).isEqualTo(1);
        assertThat(view.progress()).isNull();
        assertThat(goalService.targetFor(MEMBER, W1.plusWeeks(1)).orElseThrow().targetCount())
                .isEqualTo(3);
    }

    @Test
    void sameRuleAsJudgment() {
        targetThreeOnW1();
        LocalDateTime monNoon = W1.atTime(12, 0);
        LocalDateTime monNight = W1.atTime(20, 0);
        // 월요일 3회 중 2회만 센다(하루 2회). 화요일 운동은 다음 주 월요일 00:00에 처음 저장되어 세지 않는다
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(
                        List.of(
                                activity(1, MON, MON),
                                activity(2, monNoon, monNoon),
                                activity(3, monNight, monNight),
                                activity(4, TUE, W1.plusWeeks(1).atStartOfDay())));

        assertThat(goalService.get(MEMBER).progress())
                .isEqualTo(new WeeklyWorkoutProgress(2, false));
        assertThat(service.countedWorkouts(MEMBER, W1)).isEqualTo(2);
    }
}
