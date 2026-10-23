package com.ssafy.kkugi.domain.workout.application;

import static java.time.temporal.ChronoUnit.DAYS;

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
    static final int MAX_DAYS = 366;
    private final WorkoutScheduleRepository schedules;

    public WorkoutSchedule find(Long memberId, Long scheduleId) {
        return schedules
                .findByIdAndMemberId(scheduleId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.WORKOUT_SCHEDULE_NOT_FOUND));
    }

    public List<WorkoutSchedule> findByDate(Long memberId, LocalDate date) {
        return schedules.findByMemberIdAndScheduledDateOrderByIdAsc(memberId, date);
    }

    /** 양 끝을 포함한 기간의 본인 일정. 기간이 366일을 넘으면 거절한다(S15P31E101-97 Q4). */
    public List<WorkoutSchedule> findBetween(Long memberId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || DAYS.between(from, to) >= MAX_DAYS) {
            throw new BusinessException(ErrorCode.WORKOUT_SCHEDULE_INVALID);
        }
        return schedules.findByMemberIdAndScheduledDateBetweenOrderByScheduledDateAscIdAsc(
                memberId, from, to);
    }
}
