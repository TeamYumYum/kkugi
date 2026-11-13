package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-259 T7~T11b. 즉시 판정(D5)과 W03·W10·W14.
class WeeklyWorkoutJudgmentServiceTest extends WeeklyWorkoutJudgmentTestSupport {

    private static final LocalDateTime MON = W1.atTime(9, 0);
    private static final LocalDateTime TUE = W1.plusDays(1).atTime(9, 0);
    private static final LocalDateTime WED = W1.plusDays(2).atTime(9, 0);
    private static final LocalDateTime THU = W1.plusDays(3).atTime(9, 0);
    private static final LocalDateTime SUN = W1.plusDays(6).atTime(22, 0);

    @Test
    void sevenDayChatCountUsesReportRulesAcrossMonday() {
        var nextMonday = MON.plusWeeks(1);
        workoutsIn(MEMBER, W1, MON, TUE, SUN, SUN.plusMinutes(10), SUN.plusMinutes(20));
        workoutsIn(MEMBER, W1.plusWeeks(1), nextMonday, nextMonday.plusDays(1));
        assertThat(service.countedInPeriod(MEMBER, TUE.toLocalDate(), nextMonday.toLocalDate()))
                .isEqualTo(4);
    }

    /** W1의 목표는 3회다(첫 주는 그 전 주). */
    private void targetThreeOnW1() {
        goalFrom(MEMBER, W1.minusWeeks(1), 3);
    }

    @Test
    void achievesImmediately() {
        targetThreeOnW1();
        workoutsIn(MEMBER, W1, MON, TUE);
        service.judgeAfterWorkout(MEMBER, TUE);

        workoutsIn(MEMBER, W1, MON, TUE, WED);
        service.judgeAfterWorkout(MEMBER, WED);

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.getWeekStartDate()).isEqualTo(W1);
                            assertThat(j.isAchieved()).isTrue();
                            assertThat(j.getCountedCount()).isEqualTo(3);
                            assertThat(j.getTargetCount()).isEqualTo(3);
                        });
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));
    }

    @Test
    void notAchievedWhileInProgress() {
        targetThreeOnW1();
        workoutsIn(MEMBER, W1, MON, TUE);

        service.judgeAfterWorkout(MEMBER, TUE);

        assertThat(judgmentsOf(MEMBER)).isEmpty();
        assertThat(committedFor(MEMBER)).isEmpty();
    }

    @Test
    void noGoalNoJudgment() {
        workoutsIn(MEMBER, W1, MON, TUE, WED);

        service.judgeAfterWorkout(MEMBER, WED);

        assertThat(judgmentsOf(MEMBER)).isEmpty();
        assertThat(committedFor(MEMBER)).isEmpty();
    }

    @Test
    void alreadyJudgedWeekIsSkipped() {
        targetThreeOnW1();
        workoutsIn(MEMBER, W1, MON, TUE, WED);
        service.judgeAfterWorkout(MEMBER, WED);

        workoutsIn(MEMBER, W1, MON, TUE, WED, THU);
        service.judgeAfterWorkout(MEMBER, THU);

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(j -> assertThat(j.getCountedCount()).isEqualTo(3));
        assertThat(committedFor(MEMBER)).hasSize(1);
    }

    @Test
    void firstWeekCountsWholeWeek() {
        // 월요일에 운동하고 금요일에 처음 목표를 정한다. 운동을 더 올리지 않아도 목표 설정 직후 첫 주가 달성된다(A안, W03, 플랜 리뷰 F3)
        given(today.weekStart()).willReturn(W1);
        workoutsIn(MEMBER, W1, MON);

        goalService.set(MEMBER, 5);

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.isAchieved()).isTrue();
                            assertThat(j.getTargetCount()).isEqualTo(1);
                        });
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));

        // 두 번째 설정은 처음이 아니므로 다시 판정하지 않는다
        goalService.set(MEMBER, 4);
        assertThat(committedFor(MEMBER)).hasSize(1);
    }

    @Test
    void lateUploadOfClosedWeek() {
        // 지난주(W1)는 이미 미달성으로 마감됐다. 지난 일요일에 끝난 운동을 이번 주에 처음 올려도 바뀌지 않는다(W14)
        targetThreeOnW1();
        judgments.save(WeeklyWorkoutJudgment.of(MEMBER, W1, 2, 3, W1.plusWeeks(1).atTime(0, 1)));
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(
                        List.of(
                                activity(1, MON, MON),
                                activity(2, TUE, TUE),
                                activity(3, SUN, W1.plusWeeks(1).atTime(10, 0))));

        service.judgeAfterWorkout(MEMBER, SUN);

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.isAchieved()).isFalse();
                            assertThat(j.getCountedCount()).isEqualTo(2);
                        });
        assertThat(committedFor(MEMBER)).isEmpty();
    }

    @Test
    void lateUploadBeforeClose() {
        // 지난주(W1) 마감 전이다. 제때 저장한 두 운동으로 목표 2를 채웠고, 늦게 올린 일요일 운동은 세지 않는다. 이번 주에는 판정 행이 없다(W14, 플랜 리뷰
        // F7)
        goals.save(WeeklyWorkoutGoal.from(MEMBER, W1, WeeklyWorkoutGoalCount.of(2)));
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(
                        List.of(
                                activity(1, MON, MON),
                                activity(2, TUE, TUE),
                                activity(3, SUN, W1.plusWeeks(1).atTime(10, 0))));

        service.judgeAfterWorkout(MEMBER, SUN);

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.getWeekStartDate()).isEqualTo(W1);
                            assertThat(j.isAchieved()).isTrue();
                            assertThat(j.getCountedCount()).isEqualTo(2);
                        });
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));
    }
}
