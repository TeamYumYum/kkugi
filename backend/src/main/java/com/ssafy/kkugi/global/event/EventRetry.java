package com.ssafy.kkugi.global.event;

import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryListener;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.core.retry.Retryable;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * 커밋 뒤 이벤트 핸들러의 일시 오류를 다시 시도한다(S15P31E101-156 설계 결정 6~8). 회복 경로가 없는 핸들러와, 교착 한 번에 발행 기록의 시도를 쓰지
 * 않으려는 내구 핸들러가 쓴다. 다시 해도 결과가 같도록 핸들러가 멱등이라는 전제(ADR-0008)에 기댄다.
 *
 * <p>비관적 잠금 실패({@link PessimisticLockingFailureException})만 다시 시도 대상으로 본다. 실제로는 아래 5초 제한 때문에 교착만 다시
 * 시도된다. Growth는 이 예외를 호출자에게 넘기도록 설계되어 있다. 낙관적 충돌은 Growth 안에서 이미 다시 시도하므로 여기서 또 하지 않는다. 3회까지,
 * 100ms에서 시작해 2배씩 최대 1초 간격에 50ms 지터를 더한다.
 *
 * <p>전체 5초를 넘으면 더 시도하지 않는다. MySQL은 잠금을 50초까지 기다리므로, 대기 끝에 실패한 시도는 멈춘 트랜잭션 같은 비정상 상황이라 다시 해도 소용이 없다.
 * 교착처럼 빨리 실패한 경우만 다시 시도하게 된다.
 *
 * <p>다시 시도하기 직전에 경고 로그를 남기고, 모두 실패하면 {@value #EXHAUSTED_METRIC} 지표를 올린다. 지표 태그는 핸들러 이름뿐이다. 회원 ID 같은
 * 업무 맥락은 핸들러의 오류 로그가 남긴다. 예외를 잡지 않는 내구 핸들러에서는 발행 기록의 본문에 있다. 마지막 예외는 그대로 핸들러에 다시 던진다.
 */
@Slf4j
@Component
public class EventRetry {

    static final String EXHAUSTED_METRIC = "kkugi.event.retry.exhausted";

    static final RetryPolicy POLICY =
            RetryPolicy.builder()
                    .includes(PessimisticLockingFailureException.class)
                    .maxRetries(3)
                    .delay(Duration.ofMillis(100))
                    .multiplier(2)
                    .maxDelay(Duration.ofSeconds(1))
                    .jitter(Duration.ofMillis(50))
                    .timeout(Duration.ofSeconds(5))
                    .build();

    private final RetryTemplate template;

    @Autowired
    public EventRetry(MeterRegistry meterRegistry) {
        this(POLICY, meterRegistry);
    }

    EventRetry(RetryPolicy policy, MeterRegistry meterRegistry) {
        template = new RetryTemplate(policy);
        template.setRetryListener(
                new RetryListener() {
                    @Override
                    public void beforeRetry(RetryPolicy retryPolicy, Retryable<?> retryable) {
                        log.warn("이벤트 처리를 다시 시도한다. handler={}", retryable.getName());
                    }

                    @Override
                    public void onRetryPolicyExhaustion(
                            RetryPolicy retryPolicy, Retryable<?> retryable, RetryException e) {
                        // 다시 시도하지 않는 예외로 바로 끝난 경우도 이 콜백으로 온다. 다시 시도할 예외로 끝났을 때만 소진으로 센다
                        if (retryPolicy.shouldRetry(e.getLastException())) {
                            exhausted(meterRegistry, retryable);
                        }
                    }

                    @Override
                    public void onRetryPolicyTimeout(
                            RetryPolicy retryPolicy, Retryable<?> retryable, RetryException e) {
                        exhausted(meterRegistry, retryable);
                    }
                });
    }

    private static void exhausted(MeterRegistry meterRegistry, Retryable<?> retryable) {
        meterRegistry.counter(EXHAUSTED_METRIC, "handler", retryable.getName()).increment();
    }

    /**
     * 작업을 정책대로 다시 시도한다. 끝내 실패하면 마지막 예외를 그대로 던진다.
     *
     * @param handler 로그와 지표에 남길 핸들러 이름
     */
    public void run(String handler, Runnable task) {
        try {
            template.execute(
                    new Retryable<Void>() {
                        @Override
                        public Void execute() {
                            task.run();
                            return null;
                        }

                        @Override
                        public String getName() {
                            return handler;
                        }
                    });
        } catch (RetryException e) {
            if (e.getLastException() instanceof RuntimeException last) {
                throw last;
            }
            throw new IllegalStateException(e);
        }
    }
}
