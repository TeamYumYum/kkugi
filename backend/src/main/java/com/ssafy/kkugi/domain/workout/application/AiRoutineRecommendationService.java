package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.PreviewRoutine;
import com.ssafy.kkugi.domain.workout.application.RoutineRecommendationService.SaveRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredExercise;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.Routine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedSet;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 설문 기반 AI 루틴 추천(REQ-WORKOUT-01, D54, S15P31E101-573). 회원마다 한 주(한국 시간 월요일 시작)에 5번까지 무료로 받고, 더 받으려면
 * 이용권을 쓴다(ADR-0038). 추천을 저장했을 때만 센다. AI 실패·시간 초과·결과 확인 실패는 세지 않는다.
 *
 * <p>추천 받기는 작업 경로를 거친다(S15P31E101-807 플랜 결정 13). {@link #recommend}는 작업을 등록하고, 워커가 끝낼 때까지 짧은 읽기
 * 트랜잭션으로 작업 상태를 확인하며 기다린다. 확인 사이에는 DB 연결을 쥐지 않는다. 진행 중 제한은 새 경로와 같은 작업 행을 쓴다. 계산과 저장은 {@link
 * AiRoutineRecommendationEngine}과 {@link AiRoutineRecommendationJobRunner}에 있다.
 */
@Slf4j
@Service
public class AiRoutineRecommendationService {
    /** 기존 동기 경로가 작업을 기다리는 최대 시간. AI 읽기 제한과 같고, nginx 60초와 앱 70초보다 짧다. */
    static final Duration SYNC_WAIT = Duration.ofSeconds(55);

    /** 기존 동기 경로가 작업 상태를 확인하는 간격. */
    static final Duration SYNC_POLL_INTERVAL = Duration.ofMillis(200);

    private final AiRoutineRecommendationRepository recommendations;
    private final AiRoutineRecommendationEngine engine;
    private final AiRoutineRecommendationJobService jobService;
    private final RoutineRecommendationService ruleRecommendations;
    private final AiRoutinePassService passes;
    private final AiRoutineRecommendationJobMetrics metrics;
    private final Duration syncWait;
    private final Duration syncPollInterval;

    @Autowired
    public AiRoutineRecommendationService(
            AiRoutineRecommendationRepository recommendations,
            AiRoutineRecommendationEngine engine,
            AiRoutineRecommendationJobService jobService,
            RoutineRecommendationService ruleRecommendations,
            AiRoutinePassService passes,
            AiRoutineRecommendationJobMetrics metrics) {
        this(
                recommendations,
                engine,
                jobService,
                ruleRecommendations,
                passes,
                metrics,
                SYNC_WAIT,
                SYNC_POLL_INTERVAL);
    }

    AiRoutineRecommendationService(
            AiRoutineRecommendationRepository recommendations,
            AiRoutineRecommendationEngine engine,
            AiRoutineRecommendationJobService jobService,
            RoutineRecommendationService ruleRecommendations,
            AiRoutinePassService passes,
            AiRoutineRecommendationJobMetrics metrics,
            Duration syncWait,
            Duration syncPollInterval) {
        this.recommendations = recommendations;
        this.engine = engine;
        this.jobService = jobService;
        this.ruleRecommendations = ruleRecommendations;
        this.passes = passes;
        this.metrics = metrics;
        this.syncWait = syncWait;
        this.syncPollInterval = syncPollInterval;
    }

    /** 이번 주 사용 현황. 다음 초기화는 다음 월요일 0시(한국 시간)다. */
    @Transactional(readOnly = true)
    public Usage usage(Long memberId) {
        LocalDate week = engine.weekStart();
        List<AiRoutineRecommendation> used =
                recommendations.findAllByMemberIdAndWeekStartDateOrderByOrdinalAsc(memberId, week);
        int passCount = passes.balance(memberId);
        return new Usage(
                used.size(),
                AiRoutineRecommendationEngine.remaining(used.size()) + passCount,
                passCount,
                week.plusWeeks(1).atStartOfDay(WorkoutRecordData.SEOUL).toOffsetDateTime(),
                used.stream()
                        .map(r -> new UsageItem(r.getId(), offset(r.getCreatedAt())))
                        .toList());
    }

    /**
     * 설문으로 추천을 받는 기존 동기 경로. 서버가 만든 등록 키로 작업을 등록하고, 워커가 끝낼 때까지 최대 {@link #SYNC_WAIT} 기다린다. 트랜잭션을 열지
     * 않는다. 시간이 다하면 503이고 작업은 취소하지 않는다. 그 작업이 나중에 끝나면 사용 현황에 나타난다.
     *
     * @param weightKg 앱이 보낸 현재 체중. null이면 프로필의 시작 체중을 쓴다
     */
    public Result recommend(Long memberId, Survey request, BigDecimal weightKg) {
        metrics.legacyCall();
        Job job = jobService.register(memberId, UUID.randomUUID(), request, weightKg);
        long deadline = System.nanoTime() + syncWait.toNanos();
        while (true) {
            Job current = jobService.get(memberId, job.jobId());
            if (current.status() == AiRoutineRecommendationJobStatus.SUCCEEDED
                    && current.result() != null) {
                return current.result();
            }
            if (current.status() == AiRoutineRecommendationJobStatus.FAILED) {
                throw new BusinessException(errorCode(current.failureCode()));
            }
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                log.warn(
                        "AI 루틴 추천 작업이 {} 안에 끝나지 않아 503으로 답한다. 작업은 계속된다. memberId={}, jobId={}",
                        syncWait,
                        memberId,
                        job.jobId());
                throw AiRoutineRecommendationEngine.unavailable();
            }
            try {
                Thread.sleep(Math.max(1, Math.min(syncPollInterval.toMillis(), left / 1_000_000)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw AiRoutineRecommendationEngine.unavailable();
            }
        }
    }

    /** 작업의 실패 코드를 기존 경로의 오류로 바꾼다. 모르는 코드는 503이다. */
    private static ErrorCode errorCode(String failureCode) {
        for (ErrorCode code :
                List.of(
                        ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED,
                        ErrorCode.MEMBER_NOT_ONBOARDED,
                        ErrorCode.INVALID_INPUT)) {
            if (code.name().equals(failureCode)) {
                return code;
            }
        }
        return ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE;
    }

    /** 만든 추천을 다시 본다. 설명은 저장하지 않으므로 없다. 다른 회원의 추천은 없는 추천과 같다. */
    @Transactional(readOnly = true)
    public Result get(Long memberId, Long recommendationId) {
        return engine.result(owned(memberId, recommendationId), null);
    }

    /**
     * 고른 루틴을 규칙 추천과 같은 규칙으로 저장한다(REQ-WORKOUT-32, 플랜 결정 18-20). AI 결과에는 기본·보조 구분이 없어 보조 자리로 본다. 같은
     * 추천을 여러 번 저장할 수 있다.
     */
    @Transactional
    public List<Routine> save(Long memberId, Long recommendationId, List<SaveRoutine> selected) {
        List<StoredRoutine> routines = owned(memberId, recommendationId).getRoutines();
        Map<String, RecommendedRoutine> templates = new HashMap<>();
        for (int i = 0; i < routines.size(); i++) {
            StoredRoutine routine = routines.get(i);
            String key = AiRoutineRecommendation.key(i);
            templates.put(
                    key,
                    new RecommendedRoutine(
                            key,
                            routine.name(),
                            routine.timesPerWeek(),
                            routine.exercises().stream()
                                    .map(AiRoutineRecommendationService::slot)
                                    .toList()));
        }
        return ruleRecommendations.save(
                memberId, selected, (key, goal) -> Optional.ofNullable(templates.get(key)));
    }

    /** 저장 규칙의 자리. 세트마다 AI의 같은 값이고 보조 자리다(플랜 결정 19). */
    private static com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise slot(
            StoredExercise exercise) {
        return new com.ssafy.kkugi.domain.workout.model.RoutineRecommender.RecommendedExercise(
                null,
                exercise.bodyPart(),
                exercise.recordType(),
                false,
                exercise.restSeconds(),
                Collections.nCopies(
                        exercise.sets(),
                        new RecommendedSet(exercise.reps(), exercise.durationSeconds())));
    }

    private AiRoutineRecommendation owned(Long memberId, Long recommendationId) {
        return recommendations
                .findByIdAndMemberId(recommendationId, memberId)
                .orElseThrow(
                        () -> new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_NOT_FOUND));
    }

    private static OffsetDateTime offset(LocalDateTime seoul) {
        return seoul.atZone(WorkoutRecordData.SEOUL).toOffsetDateTime();
    }

    /** 추천 결과. {@code comment}는 추천 받기 응답에만 있고 다시 보기에서는 null이다. */
    public record Result(
            Long recommendationId,
            boolean needsMedicalNotice,
            String comment,
            int remainingCount,
            List<PreviewRoutine> routines) {}

    public record Usage(
            int usedCount,
            int remainingCount,
            int passCount,
            OffsetDateTime resetsAt,
            List<UsageItem> recommendations) {}

    public record UsageItem(Long recommendationId, OffsetDateTime createdAt) {}
}
