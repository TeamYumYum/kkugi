package com.ssafy.kkugi.domain.workout.application;

import static java.time.temporal.ChronoUnit.DAYS;

import com.ssafy.kkugi.domain.workout.model.WorkoutExerciseSetTally;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordComposition;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    /**
     * 주간 운동 판정용 조회(S15P31E101-259 D1, 정책 1장 4·5). 종료 시각(한국 시간)이 {@code [weekStart 00:00, 다음 월요일
     * 00:00)}인 본인의 삭제되지 않은 기록이다. 전체 세트는 실제 수행 구성의 세트를 상태와 관계없이 센 수이고(추가·건너뛴 세트 포함), 완료 세트는 그중 완료한
     * 수다. 세트 없이 건너뛴 종목은 {@code origin_start_order}로 대응하는 시작 종목의 세트 수를 전체에 더한다. 대응하는 시작 종목이 없으면 0이다.
     */
    public List<WeeklyWorkoutActivity> weeklyActivities(Long memberId, LocalDate weekStart) {
        List<WorkoutExerciseSetTally> tallies =
                sessions.findOwnedSetTallies(
                        memberId, weekStart.atStartOfDay(), weekStart.plusWeeks(1).atStartOfDay());
        Map<Long, List<WorkoutExerciseSetTally>> bySession = new LinkedHashMap<>();
        tallies.forEach(
                t -> bySession.computeIfAbsent(t.sessionId(), id -> new ArrayList<>()).add(t));
        return bySession.values().stream().map(WorkoutRecordQueryService::toActivity).toList();
    }

    private static WeeklyWorkoutActivity toActivity(List<WorkoutExerciseSetTally> exercises) {
        Map<Integer, Long> startSets = new LinkedHashMap<>();
        exercises.stream()
                .filter(e -> e.composition() == WorkoutRecordComposition.START)
                .forEach(e -> startSets.put(e.sortOrder(), e.totalSets()));
        long total = 0;
        long completed = 0;
        for (WorkoutExerciseSetTally e : exercises) {
            if (e.composition() != WorkoutRecordComposition.PERFORMED) {
                continue;
            }
            total += e.totalSets();
            completed += e.completedSets() == null ? 0 : e.completedSets();
            if (e.skipped() && e.totalSets() == 0 && e.originStartOrder() != null) {
                total += startSets.getOrDefault(e.originStartOrder(), 0L);
            }
        }
        WorkoutExerciseSetTally first = exercises.getFirst();
        return new WeeklyWorkoutActivity(
                first.sessionId(),
                first.endedAt(),
                first.firstSavedAt(),
                Math.toIntExact(total),
                Math.toIntExact(completed));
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
