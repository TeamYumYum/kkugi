package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.listener.MessageListener;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토픽마다, 핸들러마다 consumer group 하나를 띄운다(ADR-0036). group 이름은 핸들러 ID다. 그래서 한 핸들러가 밀리거나 실패해도 다른 핸들러의 진행에
 * 영향을 주지 않는다.
 *
 * <p>group마다 스레드는 하나다. 스레드 수가 이 경로가 동시에 쥘 수 있는 DB 연결 수의 상한이다. 밀린 이벤트는 메모리가 아니라 토픽에 남는다.
 *
 * <p>한 건을 처리할 때마다 offset을 커밋한다. 처리한 뒤 커밋하기 전에 서버가 꺼지면 같은 이벤트가 다시 오므로 핸들러는 멱등해야 한다(ADR-0008).
 *
 * <p>{@value #RETRIES}번 다시 해도 실패하면 그 핸들러 앞으로 발행 기록을 남기고 다음 이벤트로 넘어간다. 그 뒤의 재시도와 멈춤은 기존 릴레이가 맡는다. 발행
 * 기록도 남기지 못하면(DB 장애) offset을 넘기지 않고 같은 이벤트를 다시 읽는다.
 */
@Slf4j
class KafkaEventConsumers implements SmartLifecycle {

    static final int RETRIES = 2;
    private static final long RETRY_INTERVAL_MS = 200;
    private static final long SHUTDOWN_TIMEOUT_MS = 8_000;

    private final DurableEventHandlerRegistry registry;
    private final ConsumerFactory<String, String> consumers;
    private final EventPublicationDelivery delivery;
    private final JsonMapper payloads = JsonMapper.builder().build();
    private final List<ConcurrentMessageListenerContainer<String, String>> containers =
            new ArrayList<>();

    KafkaEventConsumers(
            DurableEventHandlerRegistry registry,
            ConsumerFactory<String, String> consumers,
            EventPublicationDelivery delivery) {
        this.registry = registry;
        this.consumers = consumers;
        this.delivery = delivery;
    }

    @Override
    public synchronized void start() {
        if (isRunning()) {
            return;
        }
        for (EventRoute route : registry.routes()) {
            for (Handler handler : route.handlers()) {
                containers.add(container(route, handler));
            }
        }
        containers.forEach(ConcurrentMessageListenerContainer::start);
    }

    private ConcurrentMessageListenerContainer<String, String> container(
            EventRoute route, Handler handler) {
        ContainerProperties properties = new ContainerProperties(route.topic());
        properties.setGroupId(handler.id());
        properties.setAckMode(ContainerProperties.AckMode.RECORD);
        properties.setMissingTopicsFatal(false);
        properties.setShutdownTimeout(SHUTDOWN_TIMEOUT_MS);
        properties.setMessageListener(
                (MessageListener<String, String>) message -> handle(handler, message));
        ConcurrentMessageListenerContainer<String, String> container =
                new ConcurrentMessageListenerContainer<>(consumers, properties);
        container.setBeanName(handler.id());
        container.setCommonErrorHandler(errorHandler(handler));
        return container;
    }

    private void handle(Handler handler, ConsumerRecord<String, String> message) {
        try {
            handler.invoke(payloads.readValue(message.value(), handler.eventType()));
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private CommonErrorHandler errorHandler(Handler handler) {
        DefaultErrorHandler errors =
                new DefaultErrorHandler(
                        (message, e) -> {
                            log.warn(
                                    "이벤트 처리가 거듭 실패해 발행 기록으로 옮긴다. handler={}, topic={}, partition={},"
                                            + " offset={}",
                                    handler.id(),
                                    message.topic(),
                                    message.partition(),
                                    message.offset(),
                                    e);
                            delivery.park(handler, (String) message.value());
                        },
                        new FixedBackOff(RETRY_INTERVAL_MS, RETRIES));
        // 되풀이해도 결과가 같은 예외를 골라내지 않는다. 모든 실패가 발행 기록에 남아야 사람이 찾을 수 있다
        errors.setClassifications(java.util.Map.of(), true);
        return errors;
    }

    @Override
    public synchronized void stop() {
        containers.forEach(ConcurrentMessageListenerContainer::stop);
        containers.clear();
    }

    @Override
    public synchronized boolean isRunning() {
        return !containers.isEmpty();
    }
}
