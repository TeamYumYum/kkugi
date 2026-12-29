package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationEngine.AiUnavailableException;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationEngine.Computed;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationEngine.Stored;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 집은 작업 하나를 실행한다(S15P31E101-807 플랜 결정 8·9). 워커의 실행기 스레드가 부르고, 테스트는 집기({@code SKIP LOCKED}, MySQL
 * 전용)를 건너뛰고 이 단계를 직접 부른다.
 *
 * <p>순서는 세 단계다. 짧은 읽기 트랜잭션으로 작업을 다시 읽어 설문을 얻는다. 트랜잭션 없이 AI를 부르고 결과를 확인한다. 한 쓰기 트랜잭션에서 추천을 저장하고 임대
 * 토큰 조건으로 작업을 끝낸다. 끝내기가 바뀐 행 0개를 돌려주면 임대를 잃은 것이므로 트랜잭션을 되돌려 추천을 남기지 않는다.
 *
 * <p>실패 분류는 다음과 같다. 실패해도 횟수는 세지 않는다.
 *
 * <ul>
 *   <li>AI 실패(빈 결과, 예외, 시간 초과)와 예상하지 못한 예외: 시도가 상한 미만이면 대기로 돌리고, 상한이면 {@code UNAVAILABLE}로 끝낸다.
 *   <li>결과 확인 실패(계약 밖 결과, 운동이 모두 꺼짐): 다시 해도 같으므로 곧바로 {@code UNAVAILABLE}로 끝낸다.
 *   <li>저장 때 한도 초과는 {@code LIMIT_EXCEEDED}, 프로필이 사라졌으면 {@code MEMBER_NOT_ONBOARDED}로 끝낸다.
 * </ul>
 */
@Slf4j
@Component
public class AiRoutineRecommendationJobRunner {
    /** 유일 키 충돌 뒤 다시 저장하는 횟수. 한 주의 순번을 회원의 진행 중 작업 하나만 다투므로 이보다 많이 충돌하지 않는다. */
    private static final int MAX_STORE_RETRIES = 5;

    private final AiRoutineRecommendationJobRepository jobs;
    private final AiRoutineRecommendationJobLeaseRepository leases;
    private final AiRoutineRecommendationEngine engine;
    private final AiRoutineRecommendationJobMetrics metrics;
    private final AiRoutinePassService passes;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public AiRoutineRecommendationJobRunner(
            AiRoutineRecommendationJobRepository jobs,
            AiRoutineRecommendationJobLeaseRepository leases,
            AiRoutineRecommendationEngine engine,
            AiRoutineRecommendationJobMetrics metrics,
            AiRoutinePassService passes,
            PlatformTransactionManager transactionManager) {
        this.jobs = jobs;
        this.leases = leases;
        this.engine = engine;
        this.metrics = metrics;
        this.passes = passes;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /** 집은 작업을 실행하고 결과를 돌려준다. 예외를 던지지 않는다. */
    public Outcome run(ClaimedJob claimed) {
        try {
            return execute(claimed);
        } catch (RuntimeException e) {
            // 끝내기나 대기로 돌리기 자체가 실패했다. 임대가 끝나면 다른 워커가 이어받는다
            log.error("AI 루틴 추천 작업의 상태를 남기지 못했다. jobId={}", claimed.id(), e);
            return Outcome.ABANDONED;
        }
    }

    private Outcome execute(ClaimedJob claimed) {
        Loaded job = readTx.execute(status -> load(claimed));
        if (job == null) {
            log.info("AI 루틴 추천 작업의 임대를 잃어 실행하지 않는다. jobId={}", claimed.id());
            metrics.leaseLost();
            return Outcome.LEASE_LOST;
        }
        Survey survey;
        try {
            survey = AiRoutineRecommendationSurveys.fromMap(job.survey());
        } catch (RuntimeException e) {
            log.error("AI 루틴 추천 작업의 설문을 읽지 못했다. jobId={}", claimed.id(), e);
            return fail(claimed, ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
        }

        Computed computed;
        try {
            computed = engine.compute(job.memberId(), survey, job.weightKg());
        } catch (AiUnavailableException e) {
            log.warn(
                    "AI 루틴 추천을 받지 못했다. jobId={}, attempts={}",
                    claimed.id(),
                    claimed.attempts(),
                    e.getCause());
            return retryOrFail(claimed);
        } catch (BusinessException e) {
            return fail(claimed, e.getErrorCode());
        } catch (RuntimeException e) {
            log.error("AI 루틴 추천 계산이 실패했다. jobId={}", claimed.id(), e);
            return retryOrFail(claimed);
        }

        try {
            store(claimed, job.memberId(), computed);
        } catch (LeaseLostException e) {
            log.info("AI 루틴 추천 작업의 임대를 잃어 결과를 버렸다. jobId={}", claimed.id());
            metrics.leaseLost();
            return Outcome.LEASE_LOST;
        } catch (BusinessException e) {
            return fail(claimed, e.getErrorCode());
        } catch (RuntimeException e) {
            log.error("AI 루틴 추천 저장이 실패했다. jobId={}", claimed.id(), e);
            return retryOrFail(claimed);
        }
        metrics.succeeded();
        return Outcome.SUCCEEDED;
    }

    private Loaded load(ClaimedJob claimed) {
        return jobs.findById(claimed.id())
                .filter(j -> j.getStatus() == AiRoutineRecommendationJobStatus.RUNNING)
                .filter(j -> Objects.equals(j.getLeaseToken(), claimed.leaseToken()))
                .map(j -> new Loaded(j.getMemberId(), j.getSurvey(), j.getWeightKg()))
                .orElse(null);
    }

    private void store(ClaimedJob claimed, Long memberId, Computed computed) {
        for (int retry = 0; ; retry++) {
            try {
                writeTx.executeWithoutResult(
                        status -> {
                            boolean passHeld = passes.isUsedBy(claimed.id());
                            Stored stored =
                                    engine.store(
                                            memberId,
                                            computed.routines(),
                                            computed.medicalNotice(),
                                            passHeld);
                            if (passHeld && stored.free()) {
                                // 등록한 뒤 주가 바뀌어 무료 횟수로 저장했다. 쓴 이용권을 돌려준다(ADR-0038)
                                passes.restore(claimed.id());
                            }
                            int changed =
                                    leases.succeed(
                                            claimed.id(),
                                            claimed.leaseToken(),
                                            stored.recommendationId(),
                                            computed.comment(),
                                            engine.now());
                            if (changed == 0) {
                                // 예외로 트랜잭션을 되돌려 방금 넣은 추천을 남기지 않는다(플랜 결정 8)
                                throw new LeaseLostException();
                            }
                        });
                return;
            } catch (DataIntegrityViolationException e) {
                // 같은 순번을 다른 요청이 먼저 저장했다. 새 트랜잭션에서 다시 센다
                if (retry >= MAX_STORE_RETRIES) {
                    throw e;
                }
            }
        }
    }

    private Outcome retryOrFail(ClaimedJob claimed) {
        if (claimed.attempts() >= AiRoutineRecommendationJob.MAX_ATTEMPTS) {
            return fail(claimed, ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
        }
        Integer changed =
                writeTx.execute(status -> leases.release(claimed.id(), claimed.leaseToken()));
        if (changed == null || changed == 0) {
            metrics.leaseLost();
            return Outcome.LEASE_LOST;
        }
        metrics.released();
        return Outcome.RELEASED;
    }

    private Outcome fail(ClaimedJob claimed, ErrorCode code) {
        Integer changed =
                writeTx.execute(
                        status -> {
                            int failed =
                                    leases.fail(
                                            claimed.id(),
                                            claimed.leaseToken(),
                                            code.name(),
                                            engine.now());
                            if (failed == 1) {
                                // 작업이 끝나는 것과 이용권이 돌아오는 것은 함께 커밋된다(ADR-0038)
                                passes.restore(claimed.id());
                            }
                            return failed;
                        });
        if (changed == null || changed == 0) {
            metrics.leaseLost();
            return Outcome.LEASE_LOST;
        }
        log.info("AI 루틴 추천 작업이 실패로 끝났다. jobId={}, code={}", claimed.id(), code.name());
        metrics.failed(code.name());
        return Outcome.FAILED;
    }

    /** 실행 결과. */
    public enum Outcome {
        /** 추천을 저장하고 끝냈다. */
        SUCCEEDED,
        /** 추천 없이 끝냈다. */
        FAILED,
        /** 다시 시도하려고 대기로 돌렸다. */
        RELEASED,
        /** 임대를 잃어 아무것도 남기지 않았다. */
        LEASE_LOST,
        /** 상태를 남기지 못했다. 임대가 끝나면 이어받는다. */
        ABANDONED
    }

    private record Loaded(Long memberId, Map<String, Object> survey, BigDecimal weightKg) {}

    private static final class LeaseLostException extends RuntimeException {
        LeaseLostException() {
            super("작업의 임대를 잃었다", null, false, false);
        }
    }
}
