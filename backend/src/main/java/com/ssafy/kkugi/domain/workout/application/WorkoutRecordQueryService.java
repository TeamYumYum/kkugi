package com.ssafy.kkugi.domain.workout.application;

import static java.time.temporal.ChronoUnit.DAYS;

import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutExerciseSetTally;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecentCandidate;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordComposition;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordExercise;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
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
    private final PersonalRecordRepository personalRecords;
    private final ExerciseRepository exercises;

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

    /**
     * 종목마다 가장 최근 수행 기록(D30, S15P31E101-384). 고르는 규칙은 폰(-326 결정 3)과 같다. 기록이 없는 종목은 결과에서 빠지고, 결과는 요청
     * 순서다.
     */
    // ponytail: 후보 쿼리가 회원의 해당 종목 수행 이력을 모두 읽고 종목마다 첫 줄만 쓴다. 이력이 커지면 창 함수로 종목당 한 줄만 읽는다
    public List<WorkoutRecentExercise> recentByExercise(Long memberId, List<Long> exerciseIds) {
        List<Long> ids = exerciseIds.stream().distinct().toList();
        Map<Long, WorkoutRecentCandidate> latest = new HashMap<>();
        sessions.findOwnedRecentCandidates(memberId, ids)
                .forEach(c -> latest.putIfAbsent(c.exerciseId(), c));
        if (latest.isEmpty()) {
            return List.of();
        }
        Map<Long, WorkoutRecordExercise> loaded = new HashMap<>();
        sessions.findExercisesWithSetsByIds(
                        latest.values().stream()
                                .map(WorkoutRecentCandidate::recordExerciseId)
                                .toList())
                .forEach(e -> loaded.put(e.id(), e));
        return ids.stream()
                .filter(latest::containsKey)
                .map(latest::get)
                .map(
                        c ->
                                new WorkoutRecentExercise(
                                        c.sessionId(),
                                        c.clientUuid(),
                                        c.startedAt(),
                                        c.endedAt(),
                                        loaded.get(c.recordExerciseId()).data()))
                .toList();
    }

    /**
     * 종목 하나의 현재 PR을 반복 횟수 오름차순으로 돌려준다(REQ-WORKOUT-31, Q-WORKOUT-18).
     *
     * <p>횟수마다 가장 무거운 기록 하나가 그 횟수의 현재 PR이다. 기준선(BASELINE)도 가장 무거우면 현재 PR로 보여 준다. 누적 PR 횟수를 세는 {@link
     * #personalRecordCount(Long)}이 기준선을 빼는 것과 다르다. 종목 이름은 운동 카탈로그에서 읽는다.
     *
     * <p>아직 그 종목으로 세운 기록이 없으면 빈 목록이다. 카탈로그에 없는 종목이면 {@code INVALID_INPUT}이다. 응답의 종목 이름이 필수 칸이라 이름
     * 없이 돌려줄 수 없고, 저장 경로도 없는 종목을 같은 코드로 막는다({@code WorkoutSessionService}).
     */
    public ExercisePersonalRecords currentPersonalRecords(Long memberId, Long exerciseId) {
        String name =
                exercises
                        .findById(exerciseId)
                        .map(Exercise::getNameKo)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                ErrorCode.INVALID_INPUT, "운동 종목을 찾을 수 없다"));
        return new ExercisePersonalRecords(
                exerciseId, name, personalRecords.findCurrentRecords(memberId, exerciseId));
    }

    /**
     * Growth용 공개 조회. 회원이 지금까지 세운 PR의 누적 횟수를 돌려준다(Q-GROWTH-07).
     *
     * <p>{@code kind='RECORD'}만 센다. 기준선(BASELINE)으로만 보관한 첫 기록은 PR이 아니라 세지 않는다. 종목과 반복 횟수를 가리지 않고
     * 합산한다.
     */
    public long personalRecordCount(Long memberId) {
        return personalRecords.countRecordsOwnedBy(memberId);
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
