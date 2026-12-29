package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 유실되면 안 되는 도메인 이벤트를 발행한다(S15P31E101-792 플랜 D1, ADR-0035).
 *
 * <p>Spring의 일반 이벤트 전달은 메모리에서만 일어난다. 그래서 커밋한 뒤 핸들러가 돌기 전에 서버가 꺼지거나 핸들러가 실패하면 이벤트가 사라진다. 이 발행기는
 * {@link DurableEventHandler}로 표시한 핸들러마다 발행 기록 한 줄을 발행한 쪽의 저장과 같은 트랜잭션에 쓴다. 저장과 기록이 함께 커밋되므로, 커밋된
 * 이벤트는 처리될 때까지 기록이 남는다. 커밋 직후에는 바로 전달하고, 전달되지 않은 줄은 릴레이가 다시 전달한다.
 *
 * <p>일반 {@code publishEvent}도 함께 부른다. 그래서 같은 이벤트를 듣는 기존 일반
 * 핸들러({@code @TransactionalEventListener})는 지금처럼 메모리 전달로 받고, 발행하는 쪽은 이 메서드를 한 번만 부른다. 아키텍처 규칙이
 * {@code ApplicationEventPublisher} 의존을 도메인 application 계층에만 허용하므로, 같은 일을 하는 {@link
 * ApplicationContext#publishEvent(Object)}를 부른다.
 */
@Component
public class DurableEventPublisher {

    private final DurableEventHandlerRegistry registry;
    private final EventPublicationRepository repository;
    private final EventPublicationDelivery delivery;
    private final EventPublicationTime time;
    private final ObjectProvider<KafkaOutboxPublisher> outbox;
    private final ApplicationContext context;

    DurableEventPublisher(
            DurableEventHandlerRegistry registry,
            EventPublicationRepository repository,
            EventPublicationDelivery delivery,
            EventPublicationTime time,
            ObjectProvider<KafkaOutboxPublisher> outbox,
            ApplicationContext context) {
        this.outbox = outbox;
        this.registry = registry;
        this.repository = repository;
        this.delivery = delivery;
        this.time = time;
        this.context = context;
    }

    /**
     * 이벤트를 발행한다. 발행 도메인의 application 서비스가 쓰기 트랜잭션 안에서 부른다.
     *
     * <p>이 이벤트 클래스를 받는 표시된 핸들러마다 발행 기록을 쓰고, 커밋되면 핸들러마다 바로 전달한다. 트랜잭션이 롤백되면 기록도, 일반 핸들러 전달도 없다. 이벤트는
     * 기본형, {@code String}, {@code java.time} 타입, enum, 다른 record만 담은 record여야 한다. 본문을 만들지 못하면 예외가
     * 나서 저장도 롤백된다.
     *
     * @throws IllegalTransactionStateException 트랜잭션 밖에서 부른 경우. 아무것도 기록하지 않는다
     */
    public void publish(Object event) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalTransactionStateException(
                    "DurableEventPublisher.publish는 쓰기 트랜잭션 안에서 불러야 한다. event="
                            + event.getClass().getName());
        }
        List<Handler> handlers = registry.handlersFor(event.getClass());
        KafkaOutboxPublisher topics = outbox.getIfAvailable();
        Optional<EventRoute> route =
                topics == null ? Optional.empty() : registry.routeFor(event.getClass());
        if (route.isPresent()) {
            recordForTopic(event, route.get(), topics);
        } else if (!handlers.isEmpty()) {
            record(event, handlers);
        }
        context.publishEvent(event);
    }

    /** 토픽 앞으로 한 줄만 쓴다. 커밋한 뒤에는 보내는 스레드를 깨우기만 하고 브로커를 기다리지 않는다(ADR-0039). */
    private void recordForTopic(Object event, EventRoute route, KafkaOutboxPublisher topics) {
        repository.save(
                EventPublication.forTopic(
                        event.getClass().getName(), route.id(), delivery.write(event), time.now()));
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        topics.signal();
                    }
                });
    }

    private void record(Object event, List<Handler> handlers) {
        String payload = delivery.write(event);
        LocalDateTime now = time.now();
        List<Pending> deliveries = new ArrayList<>(handlers.size());
        for (Handler handler : handlers) {
            EventPublication publication =
                    repository.save(
                            EventPublication.record(
                                    event.getClass().getName(), handler.id(), payload, now));
            deliveries.add(Pending.of(publication, handler));
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        deliveries.forEach(delivery::submit);
                    }
                });
    }
}
