package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-259 T12~T15. 주 마감(D6)과 W11·W13·W18. 마감은 W1 다음 월요일에 돈다.
class WeeklyWorkoutClosingTest extends WeeklyWorkoutJudgmentTestSupport {

    @BeforeEach
    void closingOnNextMonday() {
        given(today.weekStart()).willReturn(W1.plusWeeks(1));
    }

    private void target(long member, LocalDate from, int count) {
        goals.save(WeeklyWorkoutGoal.from(member, from, WeeklyWorkoutGoalCount.of(count)));
    }

    private List<LocalDate> judgedWeeks(long member) {
        return judgmentsOf(member).stream()
                .map(WeeklyWorkoutJudgment::getWeekStartDate)
                .sorted()
                .toList();
    }

    @Test
    void closesUnachievedWeek() {
        target(MEMBER, W1, 3);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0), W1.plusDays(2).atTime(9, 0));

        service.closeUnjudgedWeeks();

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.isAchieved()).isFalse();
                            assertThat(j.getCountedCount()).isEqualTo(2);
                            assertThat(j.getTargetCount()).isEqualTo(3);
                        });
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, false));
    }

    @Test
    void firstWeekWithoutWorkoutIsNotAchieved() {
        goalFrom(MEMBER, W1, 4);

        service.closeUnjudgedWeeks();

        assertThat(judgmentsOf(MEMBER))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.isAchieved()).isFalse();
                            assertThat(j.getCountedCount()).isZero();
                            assertThat(j.getTargetCount()).isEqualTo(1);
                        });
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, false));
    }

    @Test
    void lateProcessingStillCounts() {
        // 일요일에 제때 저장했지만 즉시 판정이 돌지 않았다(핸들러 실패). 월요일 마감이 저장 시각으로 세어 달성한다(W13)
        target(MEMBER, W1, 1);
        LocalDateTime sunday = W1.plusDays(6).atTime(23, 0);
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(List.of(activity(1, sunday, sunday.plusSeconds(30))));

        service.closeUnjudgedWeeks();

        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));
    }

    @Test
    void catchesUpRecentFourWeeks() {
        // MEMBER는 3주가 밀렸고, OTHER는 5주 전부터 목표가 있어 최근 4주만 판정한다
        target(MEMBER, W1.minusWeeks(2), 1);
        target(OTHER, W1.minusWeeks(4), 1);

        service.closeUnjudgedWeeks();

        assertThat(judgedWeeks(MEMBER)).containsExactly(W1.minusWeeks(2), W1.minusWeeks(1), W1);
        assertThat(judgedWeeks(OTHER))
                .containsExactly(W1.minusWeeks(3), W1.minusWeeks(2), W1.minusWeeks(1), W1);
        assertThat(committedFor(MEMBER)).hasSize(3);
    }

    @Test
    void oneMemberFailureDoesNotStopOthers() {
        // 회원 하나의 조회가 실패해도 다른 회원은 판정하고, 실패한 회원의 주는 다음 실행 때 다시 시도하도록 비워 둔다
        target(MEMBER, W1, 1);
        target(OTHER, W1, 1);
        given(workouts.weeklyActivities(MEMBER, W1)).willThrow(new IllegalStateException("db"));

        service.closeUnjudgedWeeks();

        assertThat(judgmentsOf(MEMBER)).isEmpty();
        assertThat(committedFor(OTHER))
                .containsExactly(new WeeklyWorkoutGoalJudged(OTHER, W1, false));
    }

    @Test
    void runTwiceSameResult() {
        target(MEMBER, W1, 1);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));

        service.closeUnjudgedWeeks();
        service.closeUnjudgedWeeks();

        assertThat(judgmentsOf(MEMBER)).hasSize(1);
        assertThat(committedFor(MEMBER))
                .containsExactly(new WeeklyWorkoutGoalJudged(MEMBER, W1, true));
    }
}
