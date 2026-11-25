package com.ssafy.kkugi.global.event;

import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.FIRST;
import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.SECOND;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.event.DurableEventTestConfig.MovableClock;
import com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers;
import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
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
// 다시 전달은 릴레이를 직접 불러 확인한다(테스트 설정은 릴레이의 정기 실행을 끈다).
@SpringBootTest
@Import(DurableEventTestConfig.class)
class DurableEventDeliveryTest {

    @Autowired private DurableEventPublisher publisher;
    @Autowired private EventPublicationRepository repository;
    @Autowired private EventPublicationRelay relay;
    @Autowired private EventPublicationDelivery delivery;
    @Autowired private DurableEventHandlerRegistry registry;
    @Autowired private MovableClock clock;
    @Autowired private RecordingHandlers handlers;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() {
        clean();
        clock.set(Instant.parse("2026-11-19T03:00:00Z"));
    }

    @AfterEach
    void tearDown() {
        clean();
        clock.reset();
    }

    private void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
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
        assertThat(rowsByHandler().get(FIRST).getProcessedAt()).isNull();

        // 기록을 만든 지 5초가 지나면 릴레이가 처리되지 않은 줄만 집는다
        clock.advance(Duration.ofSeconds(5));
        assertThat(relay.relay()).isEqualTo(1);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(rowsByHandler().get(FIRST).getAttempts()).isEqualTo(2);
        assertThat(rowsByHandler().get(FIRST).getProcessedAt()).isNotNull();
        assertThat(handlers.received(FIRST)).hasSize(2).last().isEqualTo(event);
        assertThat(handlers.received(SECOND)).hasSize(1);
    }

    // T7: 핸들러가 던진 Error는 잡지 않는다. 다시 전달로 회복할 실패가 아니므로 실행기 스레드까지 올려 보낸다. 줄은 처리되지 않은 채 남는다
    @Test
    void errorFromHandlerIsNotSwallowedAndRowStaysUnprocessed() throws InterruptedException {
        EventPublication row =
                repository.save(
                        EventPublication.record(
                                TestDurableEvent.class.getName(),
                                FIRST,
                                delivery.write(TestDurableEvent.of("t7-error")),
                                LocalDateTime.of(2026, 11, 19, 12, 0)));
        handlers.erroring.put(FIRST, true);

        // 핸들러는 이벤트 전용 스레드에서만 불리므로 같은 접두사의 스레드에서 실행한다
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread eventThread =
                new Thread(
                        () -> {
                            try {
                                delivery.deliver(
                                        Pending.of(row, registry.find(FIRST).orElseThrow()));
                            } catch (Throwable e) {
                                thrown.set(e);
                            }
                        },
                        "event-test-error");
        eventThread.start();
        eventThread.join(10_000);

        assertThat(thrown.get()).isInstanceOf(AssertionError.class);
        assertThat(handlers.received(FIRST)).hasSize(1);
        assertThat(repository.findById(row.getId()).orElseThrow().getProcessedAt()).isNull();
    }

    private Map<String, EventPublication> rowsByHandler() {
        return repository.findAll().stream()
                .collect(Collectors.toMap(EventPublication::getHandlerId, Function.identity()));
    }
}
