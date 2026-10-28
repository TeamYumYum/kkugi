package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;

// 플랜 S15P31E101-156 T9. 재시도 정책(설계 결정 7)과, 전체 시간 제한을 넘긴 시도를 다시 하지 않는 Spring 7 동작(플랜 U1)을 본다.
class EventRetryTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    @Test
    void 재시도_정책() {
        assertThat(EventRetry.POLICY.shouldRetry(new PessimisticLockingFailureException("x")))
                .isTrue();
        assertThat(EventRetry.POLICY.shouldRetry(new OptimisticLockingFailureException("x")))
                .isFalse();
        assertThat(EventRetry.POLICY.shouldRetry(new IllegalStateException("x"))).isFalse();
        assertThat(EventRetry.POLICY.getTimeout()).isEqualTo(Duration.ofSeconds(5));

        AtomicInteger calls = new AtomicInteger();
        assertThatThrownBy(
                        () ->
                                new EventRetry(meters)
                                        .run(
                                                "test",
                                                () -> {
                                                    calls.incrementAndGet();
                                                    throw new PessimisticLockingFailureException(
                                                            "lock wait");
                                                }))
                .isInstanceOf(PessimisticLockingFailureException.class);
        // 첫 시도와 재시도 3회
        assertThat(calls).hasValue(4);
        assertThat(meters.get(EventRetry.EXHAUSTED_METRIC).tag("handler", "test").counter().count())
                .isEqualTo(1);
    }

    @Test
    void 다시_시도하지_않는_예외는_소진으로_세지_않는다() {
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(
                        () ->
                                new EventRetry(meters)
                                        .run(
                                                "test",
                                                () -> {
                                                    calls.incrementAndGet();
                                                    throw new OptimisticLockingFailureException(
                                                            "version");
                                                }))
                .isInstanceOf(OptimisticLockingFailureException.class);
        assertThat(calls).hasValue(1);
        assertThat(meters.find(EventRetry.EXHAUSTED_METRIC).counter()).isNull();
    }

    @Test
    void 시간_제한을_넘긴_시도는_다시_하지_않는다() {
        RetryPolicy shortTimeout =
                RetryPolicy.builder()
                        .includes(PessimisticLockingFailureException.class)
                        .maxRetries(3)
                        .delay(Duration.ofMillis(10))
                        .timeout(Duration.ofMillis(100))
                        .build();
        AtomicInteger calls = new AtomicInteger();

        assertThatThrownBy(
                        () ->
                                new EventRetry(shortTimeout, meters)
                                        .run(
                                                "test",
                                                () -> {
                                                    calls.incrementAndGet();
                                                    sleep(200);
                                                    throw new PessimisticLockingFailureException(
                                                            "lock wait");
                                                }))
                .isInstanceOf(PessimisticLockingFailureException.class);
        assertThat(calls).hasValue(1);
        assertThat(meters.get(EventRetry.EXHAUSTED_METRIC).tag("handler", "test").counter().count())
                .isEqualTo(1);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
