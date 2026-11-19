package com.ssafy.kkugi.global.event;

import com.ssafy.kkugi.global.event.DurableEventHandlerRegistry.Handler;
import com.ssafy.kkugi.global.event.EventPublicationDelivery.Pending;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 커밋 직후 전달이 실패했거나 서버가 꺼져 전달되지 않은 발행 기록을 다시 전달한다(S15P31E101-792 플랜 D9).
 *
 * <p>먼저 차지하고 나중에 전달한다. 차례가 된 줄을 최대 {@value #BATCH_SIZE}줄 골라, 같은 트랜잭션에서 시도 횟수를 늘리고 다음 시도 시각을 미룬 뒤
 * 커밋한다. 그다음 이벤트 전용 실행기에 넘긴다. 그래서 다음 회차의 릴레이는 차지한 줄을 또 집지 않고, 전달 도중 서버가 꺼져도 그 줄은 다음 간격에 다시 집힌다. 핸들러
 * 실행 동안 커넥션이나 행 잠금을 쥐지 않는다. 서버 두 대가 같은 줄을 동시에 차지하지 않는 것은 ShedLock이 보장한다(D10). 그래서 MySQL 전용 문법인
 * {@code FOR UPDATE SKIP LOCKED}를 쓰지 않는다.
 *
 * <p>등록되지 않은 핸들러의 줄(핸들러를 지우거나 {@code id}를 바꾼 경우)과 다섯 번째 시도의 결과를 모르는 줄은 전달하지 않고 멈춘 뒤 오류 로그를 남긴다. 멈춘
 * 줄은 사람이 SQL로 되살린다(ADR-0035).
 *
 * <p>트랜잭션 경계는 {@code @Transactional} 대신 {@link TransactionOperations}로 둔다. 아키텍처 규칙이
 * {@code @Transactional}을 도메인 application 계층에만 허용하기 때문이다. 정해진 시각 실행과 서버 시작 실행은 {@link
 * EventPublicationRelayScheduler}가 맡는다.
 */
@Slf4j
@Component
class EventPublicationRelay {

    static final int BATCH_SIZE = 100;

    private final EventPublicationRepository repository;
    private final DurableEventHandlerRegistry registry;
    private final EventPublicationDelivery delivery;
    private final EventPublicationTime time;
    private final TransactionOperations transactions;

    EventPublicationRelay(
            EventPublicationRepository repository,
            DurableEventHandlerRegistry registry,
            EventPublicationDelivery delivery,
            EventPublicationTime time,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.registry = registry;
        this.delivery = delivery;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 차례가 된 줄을 차지하고, 커밋한 뒤 실행기에 넘긴다. 넘긴 줄 수를 돌려준다. */
    int relay() {
        LocalDateTime now = time.now();
        List<Pending> claimed = transactions.execute(status -> claim(now));
        claimed.forEach(delivery::submit);
        return claimed.size();
    }

    private List<Pending> claim(LocalDateTime now) {
        List<Pending> claimed = new ArrayList<>();
        for (EventPublication publication :
                repository.findDue(now, PageRequest.of(0, BATCH_SIZE))) {
            Optional<Handler> handler = registry.find(publication.getHandlerId());
            if (handler.isEmpty()) {
                publication.stop();
                log.error(
                        "등록되지 않은 핸들러의 발행 기록이라 전달을 멈춘다. handler={}, publicationId={}, eventType={}",
                        publication.getHandlerId(),
                        publication.getId(),
                        publication.getEventType());
                continue;
            }
            if (publication.hasNoAttemptLeft()) {
                // 다섯 번째 시도를 차지한 뒤 결과를 남기기 전에 서버가 꺼진 줄이다
                publication.stop();
                delivery.exhausted(
                        publication.getHandlerId(),
                        publication.getId(),
                        publication.getAttempts(),
                        null);
                continue;
            }
            publication.claim(now);
            claimed.add(Pending.of(publication, handler.get()));
        }
        return claimed;
    }
}
