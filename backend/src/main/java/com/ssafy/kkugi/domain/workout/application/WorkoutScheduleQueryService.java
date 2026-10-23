package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutSchedule;
import com.ssafy.kkugi.domain.workout.model.WorkoutScheduleRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkoutScheduleQueryService {
    private final WorkoutScheduleRepository schedules;

    public WorkoutSchedule find(Long memberId, Long scheduleId) {
        return schedules
                .findByIdAndMemberId(scheduleId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND));
    }

    public List<WorkoutSchedule> findByDate(Long memberId, LocalDate date) {
        return schedules.findByMemberIdAndScheduledDateOrderByIdAsc(memberId, date);
    }
}
