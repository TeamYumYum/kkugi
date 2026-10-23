package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.*;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class WorkoutScheduleTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 21);

    @Test
    void rejectsInvalidIdentityAndDate() {
        for (Long id : new Long[] {null, 0L, -1L}) {
            invalid(() -> WorkoutSchedule.create(id, 1L, TODAY, TODAY));
            invalid(() -> WorkoutSchedule.create(1L, id, TODAY, TODAY));
        }
        for (LocalDate date :
                new LocalDate[] {null, LocalDate.of(999, 12, 31), LocalDate.of(10000, 1, 1)}) {
            invalid(() -> WorkoutSchedule.create(1L, 1L, date, TODAY));
            invalid(() -> schedule().moveTo(date));
        }
        invalid(() -> WorkoutSchedule.create(1L, 1L, TODAY.minusDays(1), TODAY));
        invalid(() -> WorkoutSchedule.create(1L, 1L, TODAY, null));
    }

    @Test
    void allowsTodayAndFutureCreationAndPastMove() {
        assertThat(schedule().getScheduledDate()).isEqualTo(TODAY);
        var future = WorkoutSchedule.create(1L, 2L, TODAY.plusDays(1), TODAY);
        future.moveTo(TODAY.minusDays(10));
        assertThat(future.getScheduledDate()).isEqualTo(LocalDate.of(2026, 10, 11));
        assertThat(future.getRoutineId()).isEqualTo(2L);
    }

    @Test
    void completionPreventsMoveAndSecondLink() {
        var schedule = schedule();
        schedule.completeWith(7L);
        assertThat(schedule.getCompletedSessionId()).isEqualTo(7L);
        assertThatThrownBy(() -> schedule.moveTo(TODAY.plusDays(1)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED));
        assertThatThrownBy(() -> schedule.completeWith(8L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED));
        assertThat(schedule.getCompletedSessionId()).isEqualTo(7L);
        assertThat(schedule.getScheduledDate()).isEqualTo(TODAY);
    }

    @Test
    void onlyCompletedScheduleCanDetachRoutine() {
        var schedule = schedule();
        invalid(schedule::detachRoutine);
        invalid(() -> schedule.completeWith(null));
        invalid(() -> schedule.completeWith(0L));
        schedule.completeWith(9L);
        schedule.detachRoutine();
        assertThat(schedule.getRoutineId()).isNull();
        assertThat(schedule.getCompletedSessionId()).isEqualTo(9L);
    }

    private WorkoutSchedule schedule() {
        return WorkoutSchedule.create(1L, 2L, TODAY, TODAY);
    }

    private void invalid(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_INVALID));
    }
}
