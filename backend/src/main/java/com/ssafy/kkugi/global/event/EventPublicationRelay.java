package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 커밋 직후 전달이 실패했거나 서버가 꺼져 전달되지 않은 발행 기록을 다시 전달한다(S15P31E101-792 플랜 D9).
 *
 * <p>먼저 차지하고 나중에 전달한다. 차례가 된 줄을 최대 {@value #BATCH_SIZE}줄 골라, 같은 트랜잭션에서 시도 횟수를 늘리고 다음 시도 시각을 미룬 뒤
 * 커밋한다. 조회하기 전에 인스턴스의 미완료 복구 슬롯을 예약하고 이 용량만 집는다. 그다음 복구 작업을 실행기에 넘긴다. 그래서 다음 회차의 릴레이는 차지한 줄을 또 집지
 * 않고, 전달 도중 서버가 꺼져도 그 줄은 다음 간격에 다시 집힌다. 핸들러 실행 동안 커넥션이나 행 잠금을 쥐지 않는다. 정기 실행끼리는 ShedLock이 한 서버만 돌게
 * 한다(D10). 다만 시작 실행은 다른 잠금 이름을 쓰므로 정기 실행과 겹칠 수 있고, 그때 같은 줄이 두 번 전달될 수 있다. 핸들러가 유일 제약으로 멱등하므로 받아들이고,
 * 행 잠금은 두지 않는다(리뷰 U6, 후속).
 *
 * <p>등록되지 않은 핸들러의 줄은 실패한 시도처럼 다룬다. 시도 횟수를 늘리고 다음 간격으로 미루되, 실행기에는 넘기지 않고 경고 로그를 남긴다. blue/green 배포
 * 중에는 새 핸들러를 모르는 옛 서버의 릴레이가 그 줄을 집을 수 있기 때문이다. 다섯 번을 모두 쓴 줄(핸들러를 찾지 못했거나 다섯 번째 시도의 결과를 모르는 줄)은 전달하지
 * 않고 멈춘 뒤 오류 로그와 지표를 남긴다. 멈춘 줄은 사람이 SQL로 되살린다(ADR-0035).
 *
 * <p>트랜잭션 경계는 {@code @Transactional} 대신 {@link TransactionOperations}로 둔다. 아키텍처 규칙이
 * {@code @Transactional}을 도메인 application 계층에만 허용하기 때문이다. 정해진 시각 실행과 서버 시작 실행은 {@link
 * EventPublicationRelayScheduler}가 맡는다.
 */
@Slf4j
@Component
class EventPublicationRelay {

    static final int BATCH_SIZE = 200;

    private final EventPublicationRepository repository;
    private final DurableEventHandlerRegistry registry;
    private final EventPublicationDelivery delivery;
    private final EventPublicationTime time;
    private final TransactionOperations transactions;
    private final ObjectProvider<KafkaOutboxPublisher> outbox;
    private final AtomicInteger availableSlots = new AtomicInteger(BATCH_SIZE);

    EventPublicationRelay(
            EventPublicationRepository repository,
            DurableEventHandlerRegistry registry,
            EventPublicationDelivery delivery,
            EventPublicationTime time,
            PlatformTransactionManager transactionManager,
            ObjectProvider<KafkaOutboxPublisher> outbox) {
        this.outbox = outbox;
        this.repository = repository;
        this.registry = registry;
        this.delivery = delivery;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 차례가 된 줄을 차지하고, 커밋한 뒤 실행기에 넘긴다. 넘긴 줄 수를 돌려준다. */
    int relay() {
        // 회차가 겹쳐도 DB 행을 집기 전에 서버의 남은 슬롯을 원자적으로 예약한다.
        int reserved = availableSlots.getAndSet(0);
        if (reserved == 0) {
            return 0;
        }

        int transferred = 0;
        try {
            LocalDateTime now = time.now();
            List<Pending> claimed =
                    Objects.requireNonNull(transactions.execute(status -> claim(now, reserved)));
            int submitted = 0;
            for (Pending pending : claimed) {
                transferred++;
                if (delivery.submitRecovery(pending, availableSlots::incrementAndGet)) {
                    submitted++;
                }
            }
            return submitted;
        } finally {
            // 집지 못한 줄과 미등록·소진 행, 제출 전에 남긴 슬롯은 이 회차가 반환한다.
            availableSlots.addAndGet(reserved - transferred);
        }
    }

    /** Kafka를 켠 서버에서는 토픽 앞으로 쓴 줄을 {@link KafkaOutboxPublisher}가 보낸다. 끈 서버에서는 릴레이가 처리한다. */
    private List<EventPublication> due(LocalDateTime now, int limit) {
        PageRequest page = PageRequest.of(0, limit);
        return outbox.getIfAvailable() == null || registry.routeIds().isEmpty()
                ? repository.findDue(now, page)
                : repository.findDueExcept(now, registry.routeIds(), page);
    }

    private List<Pending> claim(LocalDateTime now, int limit) {
        List<Pending> claimed = new ArrayList<>();
        for (EventPublication publication : due(now, limit)) {
            if (publication.hasNoAttemptLeft()) {
                // 다섯 번째 시도를 차지한 뒤 결과를 남기기 전에 서버가 꺼졌거나, 다섯 번째에도 핸들러를 찾지 못한 줄이다
                publication.stop();
                delivery.exhausted(
                        publication.getHandlerId(),
                        publication.getId(),
                        publication.getAttempts(),
                        null);
                continue;
            }
            publication.claim(now);
            Optional<Handler> handler = registry.find(publication.getHandlerId());
            if (handler.isEmpty()) {
                // blue/green 배포 중 옛 서버의 릴레이가 새 핸들러의 줄을 집을 수 있다. 실패한 시도처럼 다음 간격으로 미뤄 새 서버가 전달하게 한다
                log.warn(
                        "등록되지 않은 핸들러의 발행 기록이라 이번 시도를 실패로 보고 미룬다. handler={}, publicationId={},"
                                + " attempts={}, eventType={}",
                        publication.getHandlerId(),
                        publication.getId(),
                        publication.getAttempts(),
                        publication.getEventType());
                continue;
            }
            claimed.add(Pending.of(publication, handler.get()));
        }
        return claimed;
    }
}
