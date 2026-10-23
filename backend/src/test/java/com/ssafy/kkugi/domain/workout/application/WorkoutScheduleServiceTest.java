package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.*;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class WorkoutScheduleServiceTest {
    @Test
    void createsUsingSeoulToday() {
        var routines = mock(RoutineRepository.class);
        var schedules = mock(WorkoutScheduleRepository.class);
        when(routines.findOwnedForUpdate(2L, 1L)).thenReturn(Optional.of(mock(Routine.class)));
        when(schedules.save(any(WorkoutSchedule.class))).thenAnswer(call -> call.getArgument(0));
        var service =
                new WorkoutScheduleService(
                        routines,
                        schedules,
                        Clock.fixed(Instant.parse("2026-10-20T15:00:00Z"), ZoneOffset.UTC));
        assertThatThrownBy(() -> service.create(1L, 2L, LocalDate.of(2026, 10, 20)))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_INVALID));
        assertThat(service.create(1L, 2L, LocalDate.of(2026, 10, 21)).getScheduledDate())
                .isEqualTo(LocalDate.of(2026, 10, 21));
        assertThat(service.create(1L, 2L, LocalDate.of(2026, 10, 22)).getScheduledDate())
                .isEqualTo(LocalDate.of(2026, 10, 22));
    }

    @Test
    void deletesOnlyUncompletedOwnedSchedule() {
        var routines = mock(RoutineRepository.class);
        var schedules = mock(WorkoutScheduleRepository.class);
        var service = new WorkoutScheduleService(routines, schedules, Clock.systemUTC());
        var open =
                WorkoutSchedule.create(
                        1L, 2L, LocalDate.of(2026, 10, 25), LocalDate.of(2026, 10, 21));
        var done =
                WorkoutSchedule.create(
                        1L, 2L, LocalDate.of(2026, 10, 25), LocalDate.of(2026, 10, 21));
        done.completeWith(9L);
        when(schedules.findOwnedForUpdate(10L, 1L)).thenReturn(Optional.of(open));
        when(schedules.findOwnedForUpdate(11L, 1L)).thenReturn(Optional.of(done));
        when(schedules.findOwnedForUpdate(12L, 1L)).thenReturn(Optional.empty());

        service.delete(1L, 10L);
        verify(schedules).delete(open);

        assertThatThrownBy(() -> service.delete(1L, 11L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED));
        assertThatThrownBy(() -> service.delete(1L, 12L))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND));
        verify(schedules, never()).delete(done);
    }

    @Test
    void deleteLocksScheduleOnly() {
        var routines = mock(RoutineRepository.class);
        var schedules = mock(WorkoutScheduleRepository.class);
        var service = new WorkoutScheduleService(routines, schedules, Clock.systemUTC());
        var open =
                WorkoutSchedule.create(
                        1L, 2L, LocalDate.of(2026, 10, 25), LocalDate.of(2026, 10, 21));
        when(schedules.findOwnedForUpdate(10L, 1L)).thenReturn(Optional.of(open));

        service.delete(1L, 10L);

        verify(schedules).findOwnedForUpdate(10L, 1L);
        verifyNoInteractions(routines);
    }
}
