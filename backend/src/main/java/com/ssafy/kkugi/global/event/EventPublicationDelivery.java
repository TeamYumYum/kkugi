package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 발행 기록 한 줄을 핸들러 하나에 전달하고, 정상으로 끝나면 처리됨으로 표시한다(S15P31E101-792 플랜 D3, D4, D5, D8).
 *
 * <p>작업 하나는 이벤트 전용 실행기에서 핸들러 실행과 처리됨 표시를 차례로 한다. 그래서 커넥션을 동시에 하나만 쥔다. 처리됨 표시를 핸들러의 트랜잭션과 묶지 않고 핸들러가
 * 돌아온 뒤 별도의 짧은 트랜잭션에서 하는 이유는, 핸들러가 FCM 같은 외부 호출을 하는 동안 커넥션을 쥐지 않게 하기 위해서다. 핸들러가 커밋한 뒤 처리됨 표시 전에 서버가
 * 꺼지면 같은 이벤트가 다시 오므로, 핸들러는 멱등해야 한다(D4).
 *
 * <p>핸들러가 예외를 던지면 기록을 그대로 둔다. 다음 시도 시각은 전달을 맡기기 전에 이미 정해 두었으므로, 그 시각이 지나면 릴레이가 다시 전달한다. 다섯 번째 시도까지
 * 실패하면 줄을 멈추고 오류 로그와 {@value #EXHAUSTED_METRIC} 지표를 남긴다. {@link Error}는 잡지 않는다. 메모리 부족 같은 JVM 문제는
 * 다시 전달로 회복할 실패가 아니고, 잡으면 실행기 스레드의 기본 처리를 가린다. 이때도 줄은 다음 시도 시각에 다시 집힌다.
 *
 * <p>트랜잭션 경계는 {@code @Transactional} 대신 메서드 안의 {@link TransactionOperations}로 둔다. 아키텍처 규칙이
 * {@code @Transactional}을 도메인 application 계층에만 허용하기 때문이다.
 */
@Slf4j
@Component
class EventPublicationDelivery {

    static final String LATENCY_METRIC = "kkugi.event.publication.latency";
    static final String EXHAUSTED_METRIC = "kkugi.event.publication.exhausted";
    static final String PARKED_METRIC = "kkugi.event.kafka.parked";

    private final EventPublicationRepository repository;
    private final EventPublicationTime time;
    private final TaskExecutor executor;
    private final TaskExecutor recoveryExecutor;
    private final TransactionOperations transactions;
    private final MeterRegistry meterRegistry;
    private final boolean dispatchEnabled;
    private final JsonMapper payloads = JsonMapper.builder().build();

    EventPublicationDelivery(
            EventPublicationRepository repository,
            EventPublicationTime time,
            @Qualifier(AsyncEventConfig.EVENT_EXECUTOR) TaskExecutor executor,
            @Qualifier(AsyncEventConfig.RELAY_EXECUTOR)
                    ObjectProvider<TaskExecutor> recoveryExecutor,
            PlatformTransactionManager transactionManager,
            MeterRegistry meterRegistry,
            @Value("${kkugi.event.publication.dispatch-enabled:true}") boolean dispatchEnabled) {
        this.repository = repository;
        this.time = time;
        this.executor = executor;
        this.recoveryExecutor = recoveryExecutor.getIfAvailable(() -> executor);
        this.transactions = new TransactionTemplate(transactionManager);
        this.meterRegistry = meterRegistry;
        this.dispatchEnabled = dispatchEnabled;
    }

    /** 이벤트 본문을 기록에 남길 JSON으로 만든다. 실패하면 예외가 나서 발행한 쪽의 저장도 롤백된다(D1). */
    String write(Object event) {
        return payloads.writeValueAsString(event);
    }

    /**
     * 커밋 직후 전달을 이벤트 전용 실행기에 넘긴다. 커밋 뒤 콜백에서는 발행한 스레드가 커넥션을 쥔 채 돌기 때문에 여기서 트랜잭션을 열지
     * 않는다(AsyncEventConfig 주석).
     */
    void submit(Pending pending) {
        // 동시성 하네스처럼 핸들러가 검사 대상이 아니면 끈다. 발행 기록 줄은 이미 같은 트랜잭션에 쓰였다.
        if (!dispatchEnabled) {
            return;
        }
        executor.execute(
                () -> {
                    if (Thread.currentThread()
                            .getName()
                            .startsWith(AsyncEventConfig.RECOVERY_THREAD_NAME_PREFIX)) {
                        // 복구가 낸 즉시 이벤트도 공유 연결 예산을 넘겨 호출자에서 실행하지 않는다.
                        log.warn("복구 스레드에서 즉시 전달을 미룬다. publicationId={}", pending.publicationId());
                        return;
                    }
                    deliver(pending);
                });
    }

    /** 복구 슬롯의 반환은 대기·실행이 끝날 때 또는 실행기에 맡기지 못했을 때 한 번만 수행한다. */
    boolean submitRecovery(Pending pending, Runnable releaseSlot) {
        if (!dispatchEnabled) {
            releaseSlot.run();
            return false;
        }
        Thread submitter = Thread.currentThread();
        AtomicBoolean submitting = new AtomicBoolean(true);
        AtomicBoolean released = new AtomicBoolean();
        Runnable releaseOnce =
                () -> {
                    if (released.compareAndSet(false, true)) {
                        releaseSlot.run();
                    }
                };
        boolean accepted = false;
        try {
            recoveryExecutor.execute(
                    () -> {
                        try {
                            if (Thread.currentThread() == submitter
                                    && submitting.getAndSet(false)) {
                                // 공유 실행기의 CallerRuns 경로에서도 복구를 호출자 스레드에서 실행하지 않는다.
                                log.warn(
                                        "복구 작업을 실행기에 두지 못했다. publicationId={}",
                                        pending.publicationId());
                                return;
                            }
                            deliver(pending);
                        } finally {
                            releaseOnce.run();
                        }
                    });
            accepted = submitting.getAndSet(false);
            return accepted;
        } catch (TaskRejectedException e) {
            // 이미 커밋된 발행 기록은 예약한 다음 시각부터 다시 가져올 수 있다.
            log.warn("복구 작업을 실행기에 두지 못했다. publicationId={}", pending.publicationId());
            return false;
        } finally {
            if (!accepted) {
                releaseOnce.run();
            }
        }
    }

    /** 핸들러를 부르고, 정상으로 끝나면 처리됨으로 표시한다. 핸들러의 예외는 밖으로 던지지 않는다. 이벤트 전용 스레드가 아닌 곳에서 불리면 핸들러를 부르지 않는다. */
    void deliver(Pending pending) {
        Handler handler = pending.handler();
        if (!Thread.currentThread().getName().startsWith(AsyncEventConfig.THREAD_NAME_PREFIX)) {
            // 대기열이 차면 넣은 스레드가 직접 실행한다(AsyncEventConfig.WarnAndCallerRuns).
            // 커밋 뒤 콜백의 요청 스레드에서 돌면 핸들러의 DB 작업이 커밋되지 않으므로 부르지 않는다.
            // 줄은 그대로 남아 릴레이가 다시 전달한다
            log.warn(
                    "이벤트 전용 스레드가 아니라 핸들러를 부르지 않는다. 릴레이가 다시 전달한다. handler={}, publicationId={},"
                            + " thread={}",
                    handler.id(),
                    pending.publicationId(),
                    Thread.currentThread().getName());
            return;
        }
        try {
            handler.invoke(payloads.readValue(pending.payload(), handler.eventType()));
        } catch (Exception e) {
            onFailure(pending, e);
            return;
        }
        markProcessed(pending);
    }

    /**
     * Kafka에서 받아 처리하지 못한 이벤트를 그 핸들러 앞의 발행 기록으로 남긴다. 이후의 재시도와 멈춤은 릴레이가 맡는다(ADR-0039). JSON으로 읽을 수 없는
     * 본문은 JSON 문자열로 감싼다. 그대로 두면 JSON 칸에 들어가지 않아 같은 이벤트에서 소비가 멈춘다.
     */
    void park(Handler handler, String payload) {
        String stored = isJson(payload) ? payload : payloads.writeValueAsString(payload);
        transactions.executeWithoutResult(
                status ->
                        repository.save(
                                EventPublication.record(
                                        handler.eventType().getName(),
                                        handler.id(),
                                        stored,
                                        time.now())));
        meterRegistry.counter(PARKED_METRIC, "handler", handler.id()).increment();
    }

    private boolean isJson(String payload) {
        if (payload == null || payload.isBlank()) {
            return false;
        }
        try {
            payloads.readTree(payload);
            return true;
        } catch (JacksonException e) {
            return false;
        }
    }

    private void onFailure(Pending pending, Exception e) {
        if (pending.attempt() < EventPublication.MAX_ATTEMPTS) {
            log.warn(
                    "이벤트 핸들러가 실패해 나중에 다시 전달한다. handler={}, publicationId={}, attempts={}",
                    pending.handler().id(),
                    pending.publicationId(),
                    pending.attempt(),
                    e);
            return;
        }
        transactions.executeWithoutResult(
                status ->
                        repository
                                .findById(pending.publicationId())
                                .filter(publication -> !publication.isProcessed())
                                .ifPresent(EventPublication::stop));
        exhausted(pending.handler().id(), pending.publicationId(), pending.attempt(), e);
    }

    /** 다시 전달하지 않기로 한 줄을 오류 로그와 지표로 남긴다. 사람이 SQL로 되살릴 수 있도록 기록 ID를 밝힌다(ADR-0035). */
    void exhausted(String handlerId, long publicationId, int attempts, Exception cause) {
        log.error(
                "이벤트 전달을 멈춘다. 다섯 번째 시도까지 실패했다. handler={}, publicationId={}, attempts={}",
                handlerId,
                publicationId,
                attempts,
                cause);
        meterRegistry.counter(EXHAUSTED_METRIC, "handler", handlerId).increment();
    }

    private void markProcessed(Pending pending) {
        LocalDateTime now = time.now();
        transactions.executeWithoutResult(
                status ->
                        repository
                                .findById(pending.publicationId())
                                .filter(publication -> !publication.isProcessed())
                                .ifPresent(publication -> publication.markProcessed(now)));
        Timer.builder(LATENCY_METRIC)
                .tag("handler", pending.handler().id())
                .register(meterRegistry)
                .record(Duration.between(pending.createdAt(), now));
    }

    /**
     * 실행기에 넘길 전달 하나. 트랜잭션 밖에서 쓰므로 entity 대신 필요한 값만 담는다.
     *
     * @param attempt 이 전달이 몇 번째 시도인지. 처음 전달이 1이다
     */
    record Pending(
            long publicationId,
            Handler handler,
            String payload,
            LocalDateTime createdAt,
            int attempt) {

        static Pending of(EventPublication publication, Handler handler) {
            return new Pending(
                    publication.getId(),
                    handler,
                    publication.getPayload(),
                    publication.getCreatedAt(),
                    publication.getAttempts());
        }
    }
}
