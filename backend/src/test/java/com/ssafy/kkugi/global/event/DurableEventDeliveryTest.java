package com.ssafy.kkugi.global.event;

import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.FIRST;
import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.SECOND;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-792 T7. 한 이벤트를 듣는 두 핸들러 중 하나만 실패하면 실패한 쪽에만 다시 전달한다.
// 다시 전달은 릴레이가 쓰는 전달 경로(EventPublicationDelivery.deliver)를 직접 불러 확인한다. 릴레이를 거치는 확인은 2단계에서 더한다.
@SpringBootTest
@Import(DurableEventTestConfig.class)
class DurableEventDeliveryTest {

    @Autowired private DurableEventPublisher publisher;
    @Autowired private EventPublicationRepository repository;
    @Autowired private EventPublicationDelivery delivery;
    @Autowired private DurableEventHandlerRegistry registry;
    @Autowired private RecordingHandlers handlers;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        repository.deleteAllInBatch();
        handlers.reset();
    }

    // T7
    @Test
    void failedHandlerStaysUnprocessedWhileOtherHandlerIsProcessed() {
        handlers.failing.put(FIRST, true);
        TestDurableEvent event = TestDurableEvent.of("t7");

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> publisher.publish(event));
        EventExecutorIdle.waitFor(eventExecutor);

        Map<String, EventPublication> rows = rowsByHandler();
        assertThat(rows.get(FIRST).getProcessedAt()).isNull();
        assertThat(rows.get(FIRST).getAttempts()).isEqualTo(1);
        assertThat(rows.get(FIRST).getNextAttemptAt()).isNotNull();
        assertThat(rows.get(SECOND).getProcessedAt()).isNotNull();
        assertThat(handlers.received(FIRST)).hasSize(1);
        assertThat(handlers.received(SECOND)).hasSize(1);
    }

    // T7
    @Test
    void redeliveryRunsOnlyFailedHandlerAndMarksItProcessed() {
        handlers.failing.put(FIRST, true);
        TestDurableEvent event = TestDurableEvent.of("t7-redeliver");
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> publisher.publish(event));
        EventExecutorIdle.waitFor(eventExecutor);
        handlers.failing.put(FIRST, false);

        EventPublication failed = rowsByHandler().get(FIRST);
        delivery.deliver(
                failed.getId(),
                registry.find(FIRST).orElseThrow(),
                failed.getPayload(),
                failed.getCreatedAt());

        assertThat(rowsByHandler().get(FIRST).getProcessedAt()).isNotNull();
        assertThat(handlers.received(FIRST)).hasSize(2).last().isEqualTo(event);
        assertThat(handlers.received(SECOND)).hasSize(1);
    }

    private Map<String, EventPublication> rowsByHandler() {
        return repository.findAll().stream()
                .collect(Collectors.toMap(EventPublication::getHandlerId, Function.identity()));
    }
}
