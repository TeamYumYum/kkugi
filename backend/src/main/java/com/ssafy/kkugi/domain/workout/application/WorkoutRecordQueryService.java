package com.ssafy.kkugi.domain.workout.application;

import static java.time.temporal.ChronoUnit.DAYS;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 완료 운동 기록 조회(REQ-WORKOUT-28). 삭제 명령은 제공하지 않는다(REQ-WORKOUT-30·D46). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class WorkoutRecordQueryService {
    static final int MAX_DAYS = 366;
    private final WorkoutSessionRepository sessions;

    /** 종료 시각의 한국 날짜가 양 끝을 포함한 기간 안인 본인 기록(Q-WORKOUT-24). 기간이 366일을 넘으면 거절한다. */
    public List<WorkoutRecordSummary> list(Long memberId, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || DAYS.between(from, to) >= MAX_DAYS) {
            throw new BusinessException(ErrorCode.WORKOUT_SESSION_RANGE_INVALID);
        }
        return sessions.findOwnedSummaries(
                memberId, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
    }

    /** 종목과 세트를 나눠 읽어 종목 수와 관계없이 쿼리 두 번으로 전체 구성을 읽는다. */
    public WorkoutSession get(Long memberId, Long sessionId) {
        WorkoutSession session =
                sessions.findOwnedWithExercises(sessionId, memberId)
                        .orElseThrow(
                                () -> new BusinessException(ErrorCode.WORKOUT_SESSION_NOT_FOUND));
        sessions.findExercisesWithSets(sessionId);
        return session;
    }
}
