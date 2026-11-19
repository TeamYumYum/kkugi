package com.ssafy.kkugi.global.event;

import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.FIRST;
import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.SECOND;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.event.DurableEventTestConfig.PlainAfterCommitListener;
import com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-792 T1–T6, T17. 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 전달이 실제로 돈다.
@SpringBootTest
@Import(DurableEventTestConfig.class)
class DurableEventPublisherTest {

    @Autowired private DurableEventPublisher publisher;
    @Autowired private EventPublicationRepository repository;
    @Autowired private RecordingHandlers handlers;
    @Autowired private PlainAfterCommitListener plainListener;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private MeterRegistry meterRegistry;

    @BeforeEach
    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        repository.deleteAllInBatch();
        handlers.reset();
        plainListener.calls.set(0);
    }

    private void publishAndCommit(TestDurableEvent event) {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> publisher.publish(event));
        EventExecutorIdle.waitFor(eventExecutor);
    }

    // T1
    @Test
    void publishRecordsOneRowPerHandlerAndDeliversEachOnceAfterCommit() {
        TestDurableEvent event = TestDurableEvent.of("t1");

        publishAndCommit(event);

        List<EventPublication> rows = repository.findAll();
        assertThat(rows)
                .extracting(EventPublication::getHandlerId)
                .containsExactlyInAnyOrder(FIRST, SECOND);
        assertThat(rows)
                .allSatisfy(
                        row -> {
                            assertThat(row.getEventType())
                                    .isEqualTo(TestDurableEvent.class.getName());
                            assertThat(row.getProcessedAt()).isNotNull();
                            assertThat(row.getAttempts()).isEqualTo(1);
                            // DB에서 다시 읽은 본문이 JSON 문자열로 한 번 더 감싸이지 않았다
                            assertThat(row.getPayload()).startsWith("{").contains("\"key\":\"t1\"");
                        });
        assertThat(handlers.received(FIRST)).hasSize(1);
        assertThat(handlers.received(SECOND)).hasSize(1);
    }

    // T2
    @Test
    void rollbackLeavesNoRowAndRunsNoHandler() {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            publisher.publish(TestDurableEvent.of("t2"));
                            status.setRollbackOnly();
                        });
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(repository.count()).isZero();
        assertThat(handlers.received(FIRST)).isEmpty();
        assertThat(handlers.received(SECOND)).isEmpty();
        assertThat(plainListener.calls).hasValue(0);
    }

    // T3
    @Test
    void publishOutsideTransactionFailsAndRecordsNothing() {
        assertThatThrownBy(() -> publisher.publish(TestDurableEvent.of("t3")))
                .isInstanceOf(IllegalTransactionStateException.class);
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(repository.count()).isZero();
        assertThat(handlers.received(FIRST)).isEmpty();
        assertThat(plainListener.calls).hasValue(0);
    }

    // T3
    @Test
    void publishInReadOnlyTransactionFails() {
        TransactionTemplate readOnly = new TransactionTemplate(transactionManager);
        readOnly.setReadOnly(true);

        assertThatThrownBy(
                        () ->
                                readOnly.executeWithoutResult(
                                        status -> publisher.publish(TestDurableEvent.of("t3r"))))
                .isInstanceOf(IllegalTransactionStateException.class);
        assertThat(repository.count()).isZero();
    }

    // T4
    @Test
    void plainAfterCommitListenerAlsoReceivesOnceAfterCommit() {
        publishAndCommit(TestDurableEvent.of("t4"));

        assertThat(plainListener.calls).hasValue(1);
    }

    // T5
    @Test
    void markedHandlerRunsOnEventThread() {
        String caller = Thread.currentThread().getName();

        publishAndCommit(TestDurableEvent.of("t5"));

        assertThat(handlers.threads(FIRST))
                .singleElement()
                .satisfies(thread -> assertThat(thread).startsWith("event-").isNotEqualTo(caller));
        assertThat(handlers.threads(SECOND))
                .singleElement()
                .satisfies(thread -> assertThat(thread).startsWith("event-"));
    }

    // T6
    @Test
    void handlerReceivesEventEqualToPublishedOne() {
        TestDurableEvent event = TestDurableEvent.of("t6");

        publishAndCommit(event);

        assertThat(handlers.received(FIRST)).containsExactly(event);
        assertThat(handlers.received(SECOND)).containsExactly(event);
    }

    // T17
    @Test
    void markingProcessedRecordsLatencyPerHandler() {
        long before = latencyCount(FIRST);

        publishAndCommit(TestDurableEvent.of("t17"));

        assertThat(latencyCount(FIRST)).isEqualTo(before + 1);
    }

    private long latencyCount(String handlerId) {
        Timer timer =
                meterRegistry
                        .find(EventPublicationDelivery.LATENCY_METRIC)
                        .tag("handler", handlerId)
                        .timer();
        return timer == null ? 0 : timer.count();
    }
}
