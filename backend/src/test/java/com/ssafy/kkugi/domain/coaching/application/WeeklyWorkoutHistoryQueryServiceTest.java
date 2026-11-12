package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WeeklyWorkoutHistoryQueryServiceTest extends WeeklyWorkoutJudgmentTestSupport {

    @Autowired private WeeklyWorkoutHistoryQueryService queries;

    @BeforeEach
    void fridayOnW1() {
        given(today.get()).willReturn(W1.plusDays(4));
        given(today.weekStart()).willReturn(W1);
    }

    @Test
    void delayedJudgmentUsesFridayNotJudgedAt() {
        goalFrom(MEMBER, W1.minusWeeks(1), 7);
        saveJudgment(MEMBER, W1, 3, 3);
        workoutsIn(
                MEMBER,
                W1,
                W1.atTime(9, 0),
                W1.plusDays(2).atTime(9, 0),
                W1.plusDays(4).atTime(9, 0));

        var result = queries.get(MEMBER);

        assertThat(currentWeek(result))
                .isEqualTo(new WeeklyWorkoutHistory.Week(W1, true, W1.plusDays(4), 3));
        // 판정 때 고정된 3회를 사용하며, 현재 목표 7회로 다시 판정하지 않는다.
        assertThat(goalService.get(MEMBER).thisWeek().targetCount()).isEqualTo(7);
        assertThat(judgmentsOf(MEMBER)).hasSize(1);
        assertThat(events.committed).isEmpty();
    }

    @Test
    void firstWeekIncludesExerciseBeforeGoalSetting() {
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));
        goalService.set(MEMBER, 7);

        var result = queries.get(MEMBER);

        assertThat(goalService.get(MEMBER).thisWeek().targetCount()).isEqualTo(1);
        assertThat(currentWeek(result).achievedOn()).isEqualTo(W1);
    }

    @Test
    void unjudgedCannotBecomeAchievedFromCurrentProgress() {
        goalFrom(MEMBER, W1.minusWeeks(1), 1);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));

        var result = queries.get(MEMBER);

        assertThat(goalService.get(MEMBER).progress().achieved()).isTrue();
        assertThat(currentWeek(result))
                .isEqualTo(new WeeklyWorkoutHistory.Week(W1, null, null, null));
        assertThat(judgmentsOf(MEMBER)).isEmpty();
    }

    @Test
    void missedIsFalseAndDoesNotReadWorkoutEvidence() {
        saveJudgment(MEMBER, W1, 2, 3);

        assertThat(currentWeek(queries.get(MEMBER)))
                .isEqualTo(new WeeklyWorkoutHistory.Week(W1, false, null, 3));
        verify(workouts, never()).weeklyActivities(eq(MEMBER), any());
    }

    @Test
    void achievedWithoutEnoughEvidenceKeepsUnknownDate() {
        saveJudgment(MEMBER, W1, 3, 3);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));

        assertThat(currentWeek(queries.get(MEMBER)))
                .isEqualTo(new WeeklyWorkoutHistory.Week(W1, true, null, 3));
    }

    @Test
    void noConfiguredGoalAndOtherMembersJudgmentStayUnknown() {
        saveJudgment(OTHER, W1, 3, 3);

        var result = queries.get(MEMBER);

        assertThat(goalService.get(MEMBER).configured()).isFalse();
        assertThat(result.weeks())
                .allSatisfy(
                        w -> {
                            assertThat(w.achieved()).isNull();
                            assertThat(w.achievedOn()).isNull();
                            // 플랜 S15P31E101-643 T12. 다른 회원의 판정 목표가 섞이지 않는다
                            assertThat(w.targetCount()).isNull();
                        });
        verify(workouts, never()).weeklyActivities(eq(MEMBER), any());
    }

    // 플랜 S15P31E101-643 T10. 판정 행의 목표 횟수를 그대로 준다. 지금 목표로 다시 계산하지 않는다
    @Test
    void judgedWeekCarriesStoredCounts() {
        goalFrom(MEMBER, W1.minusWeeks(1), 7);
        saveJudgment(MEMBER, W1.minusWeeks(1), 4, 2);
        saveJudgment(MEMBER, W1, 1, 3);

        var weeks = queries.get(MEMBER).weeks();

        assertThat(weeks)
                .filteredOn(w -> w.weekStartDate().equals(W1.minusWeeks(1)))
                .singleElement()
                .satisfies(
                        w -> {
                            assertThat(w.achieved()).isTrue();
                            assertThat(w.targetCount()).isEqualTo(2);
                        });
        assertThat(currentWeek(queries.get(MEMBER)))
                .isEqualTo(new WeeklyWorkoutHistory.Week(W1, false, null, 3));
    }

    // 플랜 S15P31E101-643 T11. 판정이 없는 주는 진행 중 달성이어도 세 칸이 모두 null이다
    @Test
    void unjudgedWeekHasNullCounts() {
        goalFrom(MEMBER, W1.minusWeeks(1), 1);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));

        var week = currentWeek(queries.get(MEMBER));

        assertThat(week.achieved()).isNull();
        assertThat(week.achievedOn()).isNull();
        assertThat(week.targetCount()).isNull();
    }

    @Test
    void readsWholeFirstWeekEvenWhenThresholdIsBeforeDisplayFrom() {
        given(today.get()).willReturn(W1.plusWeeks(4).plusDays(4));
        saveJudgment(MEMBER, W1, 1, 1);
        workoutsIn(MEMBER, W1, W1.atTime(9, 0));

        var history = queries.get(MEMBER);

        assertThat(history.from()).isEqualTo(W1.plusDays(2));
        assertThat(history.weeks().getFirst().achievedOn()).isEqualTo(W1);
    }

    @Test
    void atMostSixWholeWeeksAndOneReadPerAchievedWeek() {
        // 화요일부터 30일을 거슬러 가면 6개 주에 걸친다.
        given(today.get()).willReturn(W1.plusWeeks(5).plusDays(1));
        for (int i = 0; i < 6; i++) {
            LocalDate week = W1.plusWeeks(i);
            saveJudgment(MEMBER, week, 1, 1);
            workoutsIn(MEMBER, week, week.atTime(9, 0));
        }

        var history = queries.get(MEMBER);

        assertThat(history.weeks()).hasSize(6);
        for (int i = 0; i < 6; i++) {
            verify(workouts, times(1)).weeklyActivities(MEMBER, W1.plusWeeks(i));
        }
        assertThat(history.from()).isEqualTo(W1.plusDays(6));
        assertThat(history.to()).isEqualTo(W1.plusWeeks(5).plusDays(1));
    }

    @Test
    void evidenceFailureIsNotConvertedToUnknownOrMissed() {
        saveJudgment(MEMBER, W1, 1, 1);
        given(workouts.weeklyActivities(MEMBER, W1)).willThrow(new IllegalStateException("조회 실패"));

        assertThatThrownBy(() -> queries.get(MEMBER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("조회 실패");
    }

    @Test
    void lateUploadDoesNotCreateAchievementDate() {
        saveJudgment(MEMBER, W1, 1, 1);
        given(workouts.weeklyActivities(MEMBER, W1))
                .willReturn(
                        List.of(
                                activity(
                                        1,
                                        W1.plusDays(6).atTime(23, 50),
                                        W1.plusWeeks(1).atStartOfDay())));

        assertThat(currentWeek(queries.get(MEMBER)).achievedOn()).isNull();
    }

    private void saveJudgment(long member, LocalDate week, int counted, int target) {
        judgments.saveAndFlush(
                WeeklyWorkoutJudgment.of(
                        member, week, counted, target, LocalDateTime.of(2026, 11, 2, 0, 1)));
    }

    private WeeklyWorkoutHistory.Week currentWeek(WeeklyWorkoutHistory history) {
        return history.weeks().stream()
                .filter(w -> w.weekStartDate().equals(W1))
                .findFirst()
                .orElseThrow();
    }
}
