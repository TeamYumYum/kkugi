package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-259 T1~T4. 정책 1장 4·6·8과 W04~W08·W12·W14.
class WeeklyWorkoutCountTest {

    /** 2026-10-26은 월요일이다. */
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 26);

    private static final LocalDateTime NEXT_MONDAY = WEEK.plusWeeks(1).atStartOfDay();

    private static WeeklyWorkoutCount.Workout workout(
            long id, LocalDateTime endedAt, int total, int completed) {
        return new WeeklyWorkoutCount.Workout(id, endedAt, endedAt, total, completed);
    }

    private static int countOne(int total, int completed) {
        return WeeklyWorkoutCount.count(
                List.of(workout(1, WEEK.atTime(10, 0), total, completed)), WEEK);
    }

    @Test
    void fortyPercentRule() {
        assertThat(countOne(5, 1)).isZero();
        assertThat(countOne(5, 2)).isEqualTo(1);
        assertThat(countOne(3, 1)).isZero();
        assertThat(countOne(3, 2)).isEqualTo(1);
        assertThat(countOne(10, 2)).isZero();
        assertThat(countOne(0, 0)).isZero();
    }

    @Test
    void atMostTwoPerDay() {
        LocalDateTime tuesday = WEEK.plusDays(1).atTime(9, 0);
        List<WeeklyWorkoutCount.Workout> workouts =
                List.of(
                        workout(1, tuesday, 3, 3),
                        workout(2, tuesday.plusHours(2), 3, 3),
                        workout(3, tuesday.plusHours(4), 3, 3),
                        workout(4, WEEK.plusDays(3).atTime(9, 0), 3, 3));

        assertThat(WeeklyWorkoutCount.count(workouts, WEEK)).isEqualTo(3);
    }

    @Test
    void firstSavedWithinWeekOnly() {
        LocalDateTime sunday = WEEK.plusDays(6).atTime(23, 0);
        var savedBefore =
                new WeeklyWorkoutCount.Workout(1, sunday, NEXT_MONDAY.minusNanos(1000), 3, 3);
        var savedAtMidnight = new WeeklyWorkoutCount.Workout(2, sunday, NEXT_MONDAY, 3, 3);

        assertThat(WeeklyWorkoutCount.count(List.of(savedBefore), WEEK)).isEqualTo(1);
        assertThat(WeeklyWorkoutCount.count(List.of(savedAtMidnight), WEEK)).isZero();
    }

    @Test
    void sameSessionCountedOnce() {
        LocalDateTime ended = WEEK.atTime(10, 0);

        assertThat(
                        WeeklyWorkoutCount.count(
                                List.of(workout(7, ended, 3, 3), workout(7, ended, 3, 3)), WEEK))
                .isEqualTo(1);
    }
}
