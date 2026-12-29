package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.internals.AutoOffsetResetStrategy;
import org.apache.kafka.common.KafkaException;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.ConsumerFactory;

/** ADR-0039 T17. 브로커의 이름을 찾지 못하면 소비자를 만드는 순간 예외가 난다. 그래도 서버는 떠야 하고, 브로커가 돌아오면 소비를 시작해야 한다. */
class KafkaEventConsumersTest {

    record Event(long id) {}

    @Test
    void 소비자를_만들지_못해도_시작은_끝나고_뒤에서_다시_띄운다() throws Exception {
        AtomicInteger created = new AtomicInteger();
        ConsumerFactory<String, String> factory = mock();
        when(factory.getConfigurationProperties()).thenReturn(java.util.Map.of());
        when(factory.createConsumer(any(), any(), any(), any()))
                .thenAnswer(
                        call -> {
                            if (created.incrementAndGet() == 1) {
                                throw new KafkaException("No resolvable bootstrap urls");
                            }
                            return new MockConsumer<String, String>(
                                    AutoOffsetResetStrategy.EARLIEST.name());
                        });
        Handler handler =
                new Handler(
                        "test.on-event",
                        Event.class,
                        this,
                        Event.class.getMethod("id"),
                        getClass());
        DurableEventHandlerRegistry registry = mock();
        when(registry.routes())
                .thenReturn(
                        List.of(
                                new EventRoute(
                                        "test",
                                        Event.class,
                                        Event.class.getMethod("id"),
                                        List.of(handler))));
        KafkaEventConsumers consumers = new KafkaEventConsumers(registry, factory, mock());

        consumers.start();

        assertThat(consumers.isRunning()).isTrue();
        await().atMost(Duration.ofSeconds(10)).until(() -> created.get() == 2);
        consumers.stop();
        assertThat(consumers.isRunning()).isFalse();
    }
}
