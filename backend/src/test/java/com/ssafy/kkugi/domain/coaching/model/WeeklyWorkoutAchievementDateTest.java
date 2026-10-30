package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WeeklyWorkoutAchievementDateTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 19);

    @Test
    void usesEndDateOrderAndKeepsFirstThresholdAfterMoreWorkouts() {
        var friday = workout(1, 4, 5, 5);
        var monday = workout(2, 0, 5, 5);
        var sunday = workout(3, 6, 5, 5);
        var wednesday = workout(4, 2, 5, 5);

        assertThat(
                        WeeklyWorkoutCount.achievedOn(
                                List.of(friday, monday, sunday, wednesday), MONDAY, 3))
                .contains(MONDAY.plusDays(4));
    }

    @Test
    void dailyCapAndDuplicatesCannotMoveAchievementEarlier() {
        var monday = workout(1, 0, 3, 3);
        var workouts =
                List.of(
                        monday,
                        monday,
                        workout(2, 0, 3, 3),
                        workout(3, 0, 3, 3),
                        workout(4, 2, 3, 3));

        assertThat(WeeklyWorkoutCount.count(workouts, MONDAY)).isEqualTo(3);
        assertThat(WeeklyWorkoutCount.achievedOn(workouts, MONDAY, 3)).contains(MONDAY.plusDays(2));
        assertThat(WeeklyWorkoutCount.achievedOn(workouts, MONDAY, 4)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"5,1,false", "5,2,true", "3,1,false", "3,2,true", "0,0,false", "10,2,false"})
    void sharesExactFortyPercentRule(int total, int completed, boolean expected) {
        var workouts = List.of(workout(1, 0, total, completed));
        assertThat(WeeklyWorkoutCount.achievedOn(workouts, MONDAY, 1).isPresent())
                .isEqualTo(expected);
        assertThat(WeeklyWorkoutCount.count(workouts, MONDAY)).isEqualTo(expected ? 1 : 0);
    }

    @Test
    void serverFirstSaveDeadlineIsExclusive() {
        LocalDateTime sunday = MONDAY.plusDays(6).atTime(23, 50);
        LocalDateTime boundary = MONDAY.plusWeeks(1).atStartOfDay();
        var before = new WeeklyWorkoutCount.Workout(1, sunday, boundary.minusNanos(1000), 5, 2);
        var at = new WeeklyWorkoutCount.Workout(2, sunday, boundary, 5, 2);

        assertThat(WeeklyWorkoutCount.achievedOn(List.of(before), MONDAY, 1))
                .contains(MONDAY.plusDays(6));
        assertThat(WeeklyWorkoutCount.achievedOn(List.of(at), MONDAY, 1)).isEmpty();
    }

    private WeeklyWorkoutCount.Workout workout(long id, int offset, int total, int completed) {
        LocalDateTime endedAt = MONDAY.plusDays(offset).atTime(9, 0);
        return new WeeklyWorkoutCount.Workout(id, endedAt, endedAt, total, completed);
    }
}
