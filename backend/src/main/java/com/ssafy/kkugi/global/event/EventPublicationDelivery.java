package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 발행 기록 한 줄을 핸들러 하나에 전달하고, 정상으로 끝나면 처리됨으로 표시한다(S15P31E101-792 플랜 D3, D5, D8).
 *
 * <p>작업 하나는 이벤트 전용 실행기에서 핸들러 실행과 처리됨 표시를 차례로 한다. 그래서 커넥션을 동시에 하나만 쥔다. 처리됨 표시를 핸들러의 트랜잭션과 묶지 않고 핸들러가
 * 돌아온 뒤 별도의 짧은 트랜잭션에서 하는 이유는, 핸들러가 FCM 같은 외부 호출을 하는 동안 커넥션을 쥐지 않게 하기 위해서다. 핸들러가 커밋한 뒤 처리됨 표시 전에 서버가
 * 꺼지면 같은 이벤트가 다시 오므로, 핸들러는 멱등해야 한다(D4).
 *
 * <p>핸들러가 예외를 던지면 기록을 그대로 둔다. 기록의 다음 시도 시각이 지나면 릴레이가 다시 전달한다. 트랜잭션 경계는 {@code @Transactional} 대신
 * 메서드 안의 {@link TransactionOperations}로 둔다. 아키텍처 규칙이 {@code @Transactional}을 도메인 application 계층에만
 * 허용하기 때문이다.
 */
@Slf4j
@Component
class EventPublicationDelivery {

    static final String LATENCY_METRIC = "kkugi.event.publication.latency";

    private final EventPublicationRepository repository;
    private final EventPublicationTime time;
    private final TaskExecutor executor;
    private final TransactionOperations transactions;
    private final MeterRegistry meterRegistry;
    private final JsonMapper payloads = JsonMapper.builder().build();

    EventPublicationDelivery(
            EventPublicationRepository repository,
            EventPublicationTime time,
            @Qualifier(AsyncEventConfig.EVENT_EXECUTOR) TaskExecutor executor,
            PlatformTransactionManager transactionManager,
            MeterRegistry meterRegistry) {
        this.repository = repository;
        this.time = time;
        this.executor = executor;
        this.transactions = new TransactionTemplate(transactionManager);
        this.meterRegistry = meterRegistry;
    }

    /** 이벤트 본문을 기록에 남길 JSON으로 만든다. 실패하면 예외가 나서 발행한 쪽의 저장도 롤백된다(D1). */
    String write(Object event) {
        return payloads.writeValueAsString(event);
    }

    /**
     * 전달을 이벤트 전용 실행기에 넘기기만 한다. 커밋 뒤 콜백에서 불리므로 여기서 트랜잭션을 열지 않는다. 콜백은 발행한 스레드가 커넥션을 쥔 채 돌기
     * 때문이다(AsyncEventConfig 주석).
     */
    void submit(long publicationId, Handler handler, String payload, LocalDateTime createdAt) {
        executor.execute(() -> deliver(publicationId, handler, payload, createdAt));
    }

    /** 핸들러를 부르고, 정상으로 끝나면 처리됨으로 표시한다. 예외는 밖으로 던지지 않는다. */
    void deliver(long publicationId, Handler handler, String payload, LocalDateTime createdAt) {
        try {
            handler.invoke(payloads.readValue(payload, handler.eventType()));
        } catch (Throwable e) {
            log.warn(
                    "이벤트 핸들러가 실패해 나중에 다시 전달한다. handler={}, publicationId={}",
                    handler.id(),
                    publicationId,
                    e);
            return;
        }
        markProcessed(publicationId, handler.id(), createdAt);
    }

    private void markProcessed(long publicationId, String handlerId, LocalDateTime createdAt) {
        LocalDateTime now = time.now();
        transactions.executeWithoutResult(
                status ->
                        repository
                                .findById(publicationId)
                                .filter(publication -> !publication.isProcessed())
                                .ifPresent(publication -> publication.markProcessed(now)));
        Timer.builder(LATENCY_METRIC)
                .tag("handler", handlerId)
                .register(meterRegistry)
                .record(Duration.between(createdAt, now));
    }
}
