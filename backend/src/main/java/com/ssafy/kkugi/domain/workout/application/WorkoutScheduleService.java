package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkoutScheduleService {
    private final RoutineRepository routines;
    private final WorkoutScheduleRepository schedules;
    private final Clock clock;

    @Autowired
    public WorkoutScheduleService(RoutineRepository routines, WorkoutScheduleRepository schedules) {
        this(routines, schedules, Clock.system(WorkoutRecordData.SEOUL));
    }

    WorkoutScheduleService(
            RoutineRepository routines, WorkoutScheduleRepository schedules, Clock clock) {
        this.routines = routines;
        this.schedules = schedules;
        this.clock = clock.withZone(WorkoutRecordData.SEOUL);
    }

    @Transactional
    public WorkoutSchedule create(Long memberId, Long routineId, LocalDate scheduledDate) {
        routines.findOwnedForUpdate(routineId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKOUT_ROUTINE_NOT_FOUND));
        return schedules.save(
                WorkoutSchedule.create(memberId, routineId, scheduledDate, LocalDate.now(clock)));
    }

    @Transactional
    public WorkoutSchedule move(Long memberId, Long scheduleId, LocalDate scheduledDate) {
        var schedule =
                schedules
                        .findOwnedForUpdate(scheduleId, memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND));
        schedule.moveTo(scheduledDate);
        return schedule;
    }
}
