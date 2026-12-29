package com.ssafy.kkugi.global.event;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 처리한 지 7일이 지난 발행 기록을 지운다(S15P31E101-792 플랜 D11).
 *
 * <p>처리된 줄은 다시 전달하지 않으므로 오래 둘 이유가 없다. 7일은 처리 직후 문제가 드러났을 때 사람이 줄을 볼 수 있는 여유다. 처리되지 않은 줄과 멈춘 줄은 지우지
 * 않는다. 멈춘 줄은 사람이 SQL로 되살릴 때까지 남아야 하기 때문이다(ADR-0035). 탈퇴한 회원의 줄은 {@link MemberEventPublications}가 따로
 * 지운다.
 *
 * <p>{@value #BATCH_SIZE}줄씩 나눠 지우고, 한 묶음마다 따로 커밋한다. 한 트랜잭션으로 모두 지우면 오래 쌓인 줄이 많을 때 잠금과 undo 로그가 커져,
 * 같은 테이블에 쓰는 발행과 릴레이를 오래 막기 때문이다. ID를 먼저 고르고 {@code IN}으로 지우는 방식은 테스트(H2)와 운영(MySQL)에서 모두 돈다.
 *
 * <p>트랜잭션 경계는 {@code @Transactional} 대신 {@link TransactionOperations}로 둔다. 아키텍처 규칙이
 * {@code @Transactional}을 도메인 application 계층에만 허용하기 때문이다. 정해진 시각 실행은 {@link
 * EventPublicationCleanupScheduler}가 맡는다.
 */
@Slf4j
@Component
class EventPublicationCleanup {

    static final int BATCH_SIZE = 1_000;
    static final Duration RETENTION = Duration.ofDays(7);

    private final EventPublicationRepository repository;
    private final EventPublicationTime time;
    private final TransactionOperations transactions;

    EventPublicationCleanup(
            EventPublicationRepository repository,
            EventPublicationTime time,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.time = time;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 처리한 지 7일이 지난 줄을 모두 지우고, 지운 줄 수를 돌려준다. */
    int cleanUp() {
        LocalDateTime before = time.now().minus(RETENTION);
        int total = 0;
        while (true) {
            Integer deleted = transactions.execute(status -> deleteBatch(before));
            total += deleted;
            if (deleted < BATCH_SIZE) {
                break;
            }
        }
        if (total > 0) {
            log.info("처리한 지 7일이 지난 발행 기록을 지웠다. deleted={}, before={}", total, before);
        }
        return total;
    }

    private int deleteBatch(LocalDateTime before) {
        List<Long> ids = repository.findProcessedIdsBefore(before, PageRequest.of(0, BATCH_SIZE));
        if (!ids.isEmpty()) {
            repository.deleteAllByIdInBatch(ids);
        }
        return ids.size();
    }
}
