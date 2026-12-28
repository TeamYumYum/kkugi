package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;

class RecoveryAdmissionTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 25, 10, 0);
    private static final String HANDLER_ID = "test.recovery";

    private final EventPublicationRepository repository = mock(EventPublicationRepository.class);
    private final DurableEventHandlerRegistry registry = mock(DurableEventHandlerRegistry.class);
    private final EventPublicationDelivery delivery = mock(EventPublicationDelivery.class);
    private final Handler handler = mock(Handler.class);
    private final EventPublicationTime time = mock(EventPublicationTime.class);
    private final PlatformTransactionManager transactionManager =
            mock(PlatformTransactionManager.class);
    private final EventPublicationRelay relay =
            new EventPublicationRelay(
                    repository,
                    registry,
                    delivery,
                    time,
                    transactionManager,
                    new org.springframework.beans.factory.support.StaticListableBeanFactory()
                            .getBeanProvider(KafkaOutboxPublisher.class));

    @BeforeEach
    void configureClockAndTransaction() {
        when(time.now()).thenReturn(NOW);
        when(transactionManager.getTransaction(any()))
                .thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Test
    void backlogUsesAtMostTwoHundredSlotsAndOnlyAdmitsReleasedCapacity() {
        var rows = IntStream.range(0, 201).mapToObj(ignored -> dueRow(HANDLER_ID)).toList();
        when(repository.findDue(NOW, PageRequest.of(0, 200))).thenReturn(rows.subList(0, 200));
        when(repository.findDue(NOW, PageRequest.of(0, 1))).thenReturn(rows.subList(200, 201));
        when(registry.find(HANDLER_ID)).thenReturn(Optional.of(handler));
        var completions = new ArrayList<Runnable>();
        when(delivery.submitRecovery(any(Pending.class), any(Runnable.class)))
                .thenAnswer(invocation -> completions.add(invocation.getArgument(1)));

        assertThat(relay.relay()).isEqualTo(200);
        assertThat(relay.relay()).isZero();
        assertThat(rows.get(200).getAttempts()).isEqualTo(1);
        assertThat(rows.get(200).getNextAttemptAt()).isEqualTo(NOW);
        verify(repository).findDue(NOW, PageRequest.of(0, 200));
        verifyNoMoreInteractions(repository);

        completions.getFirst().run();
        assertThat(relay.relay()).isEqualTo(1);
        assertThat(rows.get(200).getAttempts()).isEqualTo(2);
        assertThat(relay.relay()).isZero();
        verify(repository).findDue(NOW, PageRequest.of(0, 1));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void overlappingInvocationDoesNotClaimWhileTheFirstReservationIsInsideTheTransaction()
            throws Exception {
        CountDownLatch selectingRows = new CountDownLatch(1);
        CountDownLatch continueSelecting = new CountDownLatch(1);
        when(repository.findDue(NOW, PageRequest.of(0, 200)))
                .thenAnswer(
                        invocation -> {
                            selectingRows.countDown();
                            assertThat(continueSelecting.await(5, TimeUnit.SECONDS)).isTrue();
                            return List.of();
                        });

        try (var workers = Executors.newFixedThreadPool(2)) {
            try {
                var first = workers.submit(relay::relay);
                assertThat(selectingRows.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(workers.submit(relay::relay).get(5, TimeUnit.SECONDS)).isZero();
                continueSelecting.countDown();
                assertThat(first.get(5, TimeUnit.SECONDS)).isZero();
            } finally {
                continueSelecting.countDown();
            }
        }

        verify(repository).findDue(NOW, PageRequest.of(0, 200));
        verifyNoMoreInteractions(repository);
    }

    @Test
    void failedCommitAndUnknownHandlerReturnAllReservedSlots() {
        var deliverable = dueRow(HANDLER_ID);
        var unknown = dueRow("test.unknown");
        when(registry.find(HANDLER_ID)).thenReturn(Optional.of(handler));
        when(repository.findDue(NOW, PageRequest.of(0, 200)))
                .thenReturn(List.of(deliverable))
                .thenReturn(List.of(unknown))
                .thenReturn(List.of());
        doThrow(new IllegalStateException("failed commit"))
                .doNothing()
                .when(transactionManager)
                .commit(any());

        assertThatThrownBy(relay::relay).hasMessage("failed commit");
        assertThat(relay.relay()).isZero();
        assertThat(unknown.getAttempts()).isEqualTo(2);
        assertThat(unknown.getNextAttemptAt()).isEqualTo(NOW.plusSeconds(30));
        assertThat(relay.relay()).isZero();

        verify(repository, times(3)).findDue(NOW, PageRequest.of(0, 200));
        verifyNoInteractions(delivery);
    }

    @Test
    void rejectedFifthClaimBecomesExhaustedAtTheRecordedRetryTime() {
        var row = dueRow(HANDLER_ID);
        for (int i = 0; i < 3; i++) {
            row.claim(NOW.minusHours(1));
        }
        when(registry.find(HANDLER_ID)).thenReturn(Optional.of(handler));
        when(repository.findDue(NOW, PageRequest.of(0, 200))).thenReturn(List.of(row));
        when(delivery.submitRecovery(any(Pending.class), any(Runnable.class)))
                .thenAnswer(
                        invocation -> {
                            invocation.getArgument(1, Runnable.class).run();
                            return false;
                        });

        assertThat(relay.relay()).isZero();
        assertThat(row.getAttempts()).isEqualTo(5);
        var retryAt = NOW.plusMinutes(30);
        assertThat(row.getNextAttemptAt()).isEqualTo(retryAt);
        assertThat(row.getProcessedAt()).isNull();

        when(time.now()).thenReturn(retryAt);
        when(repository.findDue(retryAt, PageRequest.of(0, 200))).thenReturn(List.of(row));
        assertThat(relay.relay()).isZero();
        assertThat(row.getNextAttemptAt()).isNull();
        assertThat(row.getProcessedAt()).isNull();
        verify(delivery).submitRecovery(any(Pending.class), any(Runnable.class));
        verify(delivery).exhausted(HANDLER_ID, row.getId(), 5, null);
    }

    @Test
    void rejectedSubmissionReturnsSlotWithoutRunningTheHandler() {
        var releaseCount = new AtomicInteger();
        var sender =
                deliveryUsing(
                        task -> {
                            throw new TaskRejectedException("closed");
                        });
        var pending = new Pending(42, handler, "{}", NOW, 2);

        assertThat(sender.submitRecovery(pending, releaseCount::incrementAndGet)).isFalse();
        assertThat(releaseCount.get()).isOne();
        verifyNoInteractions(handler, repository);
    }

    @Test
    void callerRunsDoesNotExecuteARecoveryHandlerEvenOnAnEventThread() throws Exception {
        var releaseCount = new AtomicInteger();
        var sender = deliveryUsing(Runnable::run);
        var pending = new Pending(42, handler, "{}", NOW, 2);

        try (var eventThread =
                Executors.newSingleThreadExecutor(task -> new Thread(task, "event-test-caller"))) {
            boolean accepted =
                    eventThread
                            .submit(
                                    () ->
                                            sender.submitRecovery(
                                                    pending, releaseCount::incrementAndGet))
                            .get(5, TimeUnit.SECONDS);
            assertThat(accepted).isFalse();
        }

        assertThat(releaseCount.get()).isOne();
        verifyNoInteractions(handler, repository);
    }

    @Test
    void recoveryWorkerDoesNotRunAnImmediateDeliveryOnSaturation() throws Exception {
        var sender = deliveryUsing(Runnable::run);
        var pending = new Pending(42, handler, "{}", NOW, 2);

        try (var worker =
                Executors.newSingleThreadExecutor(
                        task -> new Thread(task, "event-recovery-test"))) {
            worker.submit(() -> sender.submit(pending)).get(5, TimeUnit.SECONDS);
        }

        verifyNoInteractions(handler, repository);
    }

    @Test
    void recoveryUsesTheDedicatedWorkerAndReleasesAfterCompletion() throws Exception {
        var complete = new CountDownLatch(1);
        doReturn(TestDurableEvent.class).when(handler).eventType();
        try (var worker =
                Executors.newSingleThreadExecutor(
                        task -> new Thread(task, "event-recovery-test"))) {
            var factory = new StaticListableBeanFactory();
            factory.addBean("recovery", (TaskExecutor) worker::execute);
            TaskExecutor immediate =
                    task -> {
                        throw new AssertionError("recovery entered the immediate executor");
                    };
            var sender =
                    new EventPublicationDelivery(
                            repository,
                            time,
                            immediate,
                            factory.getBeanProvider(TaskExecutor.class),
                            transactionManager,
                            new SimpleMeterRegistry(),
                            true);
            var event = TestDurableEvent.of("dedicated");
            var pending = new Pending(42, handler, sender.write(event), NOW, 2);

            assertThat(sender.submitRecovery(pending, complete::countDown)).isTrue();
            assertThat(complete.await(5, TimeUnit.SECONDS)).isTrue();
            verify(handler).invoke(event);
            verify(repository).findById(42L);
        }
    }

    private EventPublicationDelivery deliveryUsing(TaskExecutor executor) {
        var factory = new StaticListableBeanFactory();
        factory.addBean("recovery", executor);
        return new EventPublicationDelivery(
                repository,
                time,
                executor,
                factory.getBeanProvider(TaskExecutor.class),
                transactionManager,
                new SimpleMeterRegistry(),
                true);
    }

    private EventPublication dueRow(String handlerId) {
        var publication =
                EventPublication.record(
                        TestDurableEvent.class.getName(), handlerId, "{}", NOW.minusSeconds(5));
        ReflectionTestUtils.setField(
                publication, "id", (long) System.identityHashCode(publication));
        return publication;
    }
}
