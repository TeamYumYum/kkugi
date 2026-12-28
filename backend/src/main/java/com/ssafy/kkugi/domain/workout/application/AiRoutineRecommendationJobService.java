package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationService.Result;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 루틴 추천 작업의 등록과 조회(S15P31E101-807 플랜 결정 2-5).
 *
 * <p>등록은 AI 없이 확인할 수 있는 것을 모두 확인한 뒤 작업 행을 만든다. 같은 회원의 진행 중 작업은 하나다. MySQL에서는 생성 열의 유일 키가 동시 등록을 막고,
 * 등록 전의 진행 중 수 확인은 H2 테스트와 흔한 경우의 빠른 409를 맡는다. 유일 키에 걸리면 같은 등록 키의 작업을 다시 찾고, 없으면 진행 중 작업 때문이므로
 * 409다.
 *
 * <p>등록은 트랜잭션을 직접 연다. 유일 키에 걸린 트랜잭션은 되돌려야 하므로 같은 등록 키를 다시 찾는 일은 새 트랜잭션에서 해야 하기 때문이다. 커밋한 뒤 같은 JVM의
 * 워커를 깨운다.
 */
@Slf4j
@Service
public class AiRoutineRecommendationJobService {
    private final AiRoutineRecommendationJobRepository jobs;
    private final AiRoutineRecommendationRepository recommendations;
    private final AiRoutineRecommendationEngine engine;
    private final AiRoutinePassService passes;
    private final ObjectProvider<AiRoutineRecommendationWakeup> wakeups;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public AiRoutineRecommendationJobService(
            AiRoutineRecommendationJobRepository jobs,
            AiRoutineRecommendationRepository recommendations,
            AiRoutineRecommendationEngine engine,
            AiRoutinePassService passes,
            ObjectProvider<AiRoutineRecommendationWakeup> wakeups,
            PlatformTransactionManager transactionManager) {
        this.jobs = jobs;
        this.recommendations = recommendations;
        this.engine = engine;
        this.passes = passes;
        this.wakeups = wakeups;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /**
     * 추천 작업을 등록한다. 확인 순서는 기존 동기 경로와 같고, 한도(429)를 진행 중(409)보다 먼저 본다. 한도는 저장된 추천과 진행 중 작업을 합쳐 센다.
     *
     * @param clientRequestId 앱이 만든 등록 키. 같은 값이면 상태와 관계없이 처음 만든 작업을 돌려준다
     * @param weightKg 앱이 보낸 현재 체중. null이면 워커가 프로필의 시작 체중을 쓴다
     * @throws BusinessException 설문 규칙 {@code INVALID_INPUT}(400), 한도 {@code LIMIT_EXCEEDED}(429),
     *     진행 중 {@code IN_PROGRESS}(409), 프로필 없음 {@code MEMBER_NOT_ONBOARDED}(403), 후보 검사 {@code
     *     INVALID_INPUT}(400)·{@code UNAVAILABLE}(503)
     */
    public Job register(Long memberId, UUID clientRequestId, Survey survey, BigDecimal weightKg) {
        if (memberId == null || clientRequestId == null || survey == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        AiRoutineRecommendationEngine.checkSurvey(survey);
        Survey cleaned = AiRoutineRecommendationEngine.withoutBlankNotes(survey);
        Job job;
        try {
            job =
                    writeTx.execute(
                            status -> registerInTx(memberId, clientRequestId, cleaned, weightKg));
        } catch (DataIntegrityViolationException e) {
            // 같은 등록 키가 먼저 들어갔거나(멱등), 다른 등록 키의 진행 중 작업이 먼저 들어갔다(409)
            job =
                    readTx.execute(
                            status ->
                                    jobs.findByMemberIdAndClientRequestId(
                                                    memberId, clientRequestId.toString())
                                            .map(this::view)
                                            .orElse(null));
            if (job == null) {
                throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
            }
        }
        if (job.status().isActive()) {
            wake();
        }
        return job;
    }

    private Job registerInTx(
            Long memberId, UUID clientRequestId, Survey survey, BigDecimal weightKg) {
        var existing = jobs.findByMemberIdAndClientRequestId(memberId, clientRequestId.toString());
        if (existing.isPresent()) {
            return view(existing.get());
        }
        long active = jobs.countActiveByMemberId(memberId);
        long saved = recommendations.countByMemberIdAndWeekStartDate(memberId, engine.weekStart());
        // 무료 5회를 먼저 쓰고, 다 쓴 뒤에는 이용권을 한 장 쓴다(ADR-0038)
        boolean needsPass = saved + active >= AiRoutineRecommendation.WEEKLY_LIMIT;
        if (needsPass && passes.balance(memberId) == 0) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        }
        if (active > 0) {
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
        }
        engine.checkRegistrable(memberId, survey);
        AiRoutineRecommendationJob job =
                jobs.saveAndFlush(
                        AiRoutineRecommendationJob.register(
                                memberId,
                                clientRequestId,
                                AiRoutineRecommendationSurveys.toMap(survey),
                                weightKg,
                                engine.now()));
        if (needsPass && !passes.use(memberId, job.getId())) {
            // 잔액을 본 뒤 다른 요청이 마지막 이용권을 썼다. 작업 등록도 함께 되돌린다
            throw new BusinessException(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        }
        return view(job);
    }

    /**
     * 작업을 본다. 다른 회원의 작업은 없는 작업과 같다. 성공했으면 추천 결과를, 실패했으면 실패 코드를 함께 준다.
     *
     * @throws BusinessException {@code WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND}(404)
     */
    @Transactional(readOnly = true)
    public Job get(Long memberId, Long jobId) {
        return jobs.findByIdAndMemberId(jobId, memberId)
                .map(this::view)
                .orElseThrow(
                        () ->
                                new BusinessException(
                                        ErrorCode.WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND));
    }

    private Job view(AiRoutineRecommendationJob job) {
        Result result = null;
        if (job.getStatus() == AiRoutineRecommendationJobStatus.SUCCEEDED
                && job.getRecommendationId() != null) {
            result =
                    recommendations
                            .findById(job.getRecommendationId())
                            .map(r -> engine.result(r, job.getComment()))
                            .orElse(null);
        }
        return new Job(job.getId(), job.getStatus(), result, job.getFailureCode());
    }

    private void wake() {
        try {
            wakeups.orderedStream().forEach(AiRoutineRecommendationWakeup::wake);
        } catch (RuntimeException e) {
            // 깨우지 못해도 워커의 주기 조회가 줍는다
            log.warn("AI 루틴 추천 워커를 깨우지 못했다. 주기 조회가 작업을 줍는다.", e);
        }
    }

    /**
     * 작업 상태.
     *
     * @param result {@code SUCCEEDED}일 때만 있다. 설명 포함
     * @param failureCode {@code FAILED}일 때만 있다. 오류 코드 이름이다
     */
    public record Job(
            Long jobId,
            AiRoutineRecommendationJobStatus status,
            Result result,
            String failureCode) {}
}
