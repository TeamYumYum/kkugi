package com.ssafy.kkugi.domain.workout.application;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/**
 * AI 루틴 추천 작업의 지표(S15P31E101-807 플랜 결정 12·14). 강제 종료 실험과 기존 경로 제거 판단에 쓴다.
 *
 * <p>대기 작업 수와 가장 오래 기다린 작업의 대기 시간은 워커가 주기 조회 때 갱신한 값을 게이지로 내보낸다. 수집 요청마다 DB를 읽지 않으려는 것이다. 워커가 꺼진
 * 서버에서는 0으로 남는다.
 */
@Component
public class AiRoutineRecommendationJobMetrics {
    static final String PENDING_METRIC = "kkugi.workout.ai-routine.jobs.pending";
    static final String OLDEST_WAIT_METRIC = "kkugi.workout.ai-routine.jobs.oldest-wait";
    static final String COMPLETED_METRIC = "kkugi.workout.ai-routine.jobs.completed";
    static final String RELEASED_METRIC = "kkugi.workout.ai-routine.jobs.released";
    static final String LEASE_LOST_METRIC = "kkugi.workout.ai-routine.jobs.lease-lost";
    static final String RESUMED_METRIC = "kkugi.workout.ai-routine.jobs.resumed";
    static final String LEGACY_CALLS_METRIC = "kkugi.workout.ai-routine.legacy-calls";

    private final MeterRegistry registry;
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong oldestWaitSeconds = new AtomicLong();

    public AiRoutineRecommendationJobMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder(PENDING_METRIC, pending, AtomicLong::get)
                .description("워커를 기다리는 AI 루틴 추천 작업 수")
                .register(registry);
        Gauge.builder(OLDEST_WAIT_METRIC, oldestWaitSeconds, AtomicLong::get)
                .description("가장 오래 기다린 AI 루틴 추천 작업의 대기 시간")
                .baseUnit("seconds")
                .register(registry);
    }

    void backlog(long pendingCount, long oldestWait) {
        pending.set(pendingCount);
        oldestWaitSeconds.set(oldestWait);
    }

    /** 성공으로 끝났다. */
    void succeeded() {
        registry.counter(COMPLETED_METRIC, "result", "succeeded", "code", "none").increment();
    }

    /** 실패로 끝났다. 시도가 다해 집기에서 끝낸 작업도 여기에 센다. */
    void failed(String code) {
        registry.counter(COMPLETED_METRIC, "result", "failed", "code", code).increment();
    }

    /** 다시 시도하려고 대기로 돌렸다. */
    void released() {
        registry.counter(RELEASED_METRIC).increment();
    }

    /** 실행 중 임대를 잃어 결과를 버렸다. */
    void leaseLost() {
        registry.counter(LEASE_LOST_METRIC).increment();
    }

    /** 임대가 끝난 작업을 이어받았다. */
    void resumed() {
        registry.counter(RESUMED_METRIC).increment();
    }

    /** 기존 동기 경로가 불렸다. 7일 동안 0건이면 그 경로를 지울 수 있다(플랜 결정 14). */
    void legacyCall() {
        registry.counter(LEGACY_CALLS_METRIC).increment();
    }
}
