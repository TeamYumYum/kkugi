package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import java.util.List;
import org.springframework.boot.test.context.TestComponent;

/** 발행 기록을 부르는 스레드에서 바로 전달한다. 불변식 검사가 전달 시점을 정하려고 쓴다. */
@TestComponent
public class EventPump {
    private final EventPublicationRepository repository;
    private final EventPublicationDelivery delivery;
    private final DurableEventHandlerRegistry registry;
    private final EventPublicationCleanup cleanup;

    EventPump(
            EventPublicationRepository repository,
            EventPublicationDelivery delivery,
            DurableEventHandlerRegistry registry,
            EventPublicationCleanup cleanup) {
        this.repository = repository;
        this.delivery = delivery;
        this.registry = registry;
        this.cleanup = cleanup;
    }

    /**
     * 처리되지 않은 기록을 한 번씩 전달한다. 스레드 이름은 {@code event-}로 시작해야 한다.
     *
     * @param times 기록 하나를 전달하는 횟수. 2면 결과를 남기기 전에 서버가 꺼져 다시 전달한 경우와 같다
     * @return 전달한 기록 수
     */
    public int deliver(List<Long> ids, int times) {
        int delivered = 0;
        for (EventPublication publication : repository.findAllById(ids)) {
            if (publication.isProcessed()) {
                continue;
            }
            Pending pending =
                    Pending.of(
                            publication, registry.find(publication.getHandlerId()).orElseThrow());
            for (int i = 0; i < times; i++) {
                delivery.deliver(pending);
            }
            delivered++;
        }
        return delivered;
    }

    /** 보관 기간이 지난 기록을 지운다. */
    public void cleanUp() {
        cleanup.cleanUp();
    }
}
