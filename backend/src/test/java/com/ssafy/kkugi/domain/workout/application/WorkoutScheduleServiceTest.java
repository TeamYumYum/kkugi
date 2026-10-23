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
}
