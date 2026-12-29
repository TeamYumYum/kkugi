package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.support.SendResult;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

/** ADR-0039 T16. 한 회차에서 일부만 확인받은 경우를 본다. */
class KafkaOutboxPublisherTest {

    private static final String ROUTE_ID = "kafka.test.ordered";

    record Ordered(long id) {}

    private final EventPublicationRepository repository = mock();
    private final KafkaOperations<String, String> kafka = mock();
    private final DurableEventHandlerRegistry registry = mock();
    private KafkaOutboxPublisher publisher;

    @BeforeEach
    void setUp() throws Exception {
        EventRoute route =
                new EventRoute(
                        "test.ordered", Ordered.class, Ordered.class.getMethod("id"), List.of());
        when(registry.route(ROUTE_ID)).thenReturn(route);
        when(registry.routeIds()).thenReturn(List.of(ROUTE_ID));
        EventPublicationTime time = mock();
        when(time.now()).thenReturn(LocalDateTime.of(2026, 1, 1, 0, 0));
        List<EventPublication> due =
                LongStream.rangeClosed(1, 3).mapToObj(KafkaOutboxPublisherTest::row).toList();
        when(repository.lockDueForTopics(any(), any(), any())).thenReturn(due);
        publisher =
                new KafkaOutboxPublisher(
                        registry,
                        repository,
                        time,
                        mock(PlatformTransactionManager.class),
                        kafka,
                        () -> {},
                        new SimpleMeterRegistry());
    }

    @Test
    void 확인받은_줄만_처리됨으로_표시한다() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenReturn(CompletableFuture.completedFuture(null));
        CompletableFuture<SendResult<String, String>> lost = new CompletableFuture<>();
        when(kafka.send(anyString(), eq("2"), anyString())).thenReturn(lost);
        CompletableFuture.runAsync(
                () -> lost.completeExceptionally(new KafkaException("확인을 받지 못했다")),
                CompletableFuture.delayedExecutor(100, TimeUnit.MILLISECONDS));

        assertThatThrownBy(publisher::publishBatch).hasRootCauseMessage("확인을 받지 못했다");

        verify(repository).markProcessed(eq(List.of(1L, 3L)), any());
    }

    // 막히는 전송을 줄마다 되풀이하면 500줄 회차가 8분 넘게 걸린다
    @Test
    void 토픽_정보를_얻지_못하면_나머지를_보내지_않는다() {
        when(kafka.send(anyString(), anyString(), anyString()))
                .thenThrow(new KafkaException("토픽 정보를 얻지 못했다"));

        assertThatThrownBy(publisher::publishBatch).hasRootCauseMessage("토픽 정보를 얻지 못했다");

        verify(kafka, times(1)).send(anyString(), anyString(), anyString());
        verify(repository, never()).markProcessed(any(), any());
    }

    private static EventPublication row(long id) {
        EventPublication row =
                EventPublication.forTopic(
                        Ordered.class.getName(),
                        ROUTE_ID,
                        "{\"id\":" + id + "}",
                        LocalDateTime.of(2026, 1, 1, 0, 0));
        ReflectionTestUtils.setField(row, "id", id);
        assertThat(row.isStopped()).isFalse();
        return row;
    }
}
