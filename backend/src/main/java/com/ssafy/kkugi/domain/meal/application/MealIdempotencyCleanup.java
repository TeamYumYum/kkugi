package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealIdempotencyKeyRepository;
import java.time.LocalDateTime;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 보관 기간이 지난 식사 멱등 키를 지운다. {@value #BATCH_SIZE}줄씩 나눠 커밋해, 한 번에 많이 지우며 쓰는 쪽을 오래 막지 않게 한다. 정해진 시각 실행은
 * {@link MealIdempotencyCleanupScheduler}가 맡는다.
 */
@Slf4j
@Component
class MealIdempotencyCleanup {

    static final int BATCH_SIZE = 1_000;

    private final MealIdempotencyKeyRepository repository;
    private final MealClock clock;
    private final TransactionOperations transactions;

    MealIdempotencyCleanup(
            MealIdempotencyKeyRepository repository,
            MealClock clock,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    /** 만료된 줄을 모두 지우고, 지운 줄 수를 돌려준다. */
    int cleanUp() {
        LocalDateTime now = clock.now();
        int total = 0;
        while (true) {
            Integer deleted = transactions.execute(status -> deleteBatch(now));
            total += deleted;
            if (deleted < BATCH_SIZE) {
                break;
            }
        }
        if (total > 0) {
            log.info("보관 기간이 지난 식사 멱등 키를 지웠다. deleted={}, now={}", total, now);
        }
        return total;
    }

    private int deleteBatch(LocalDateTime now) {
        List<Long> ids = repository.findExpiredIds(now, PageRequest.of(0, BATCH_SIZE));
        if (!ids.isEmpty()) {
            repository.deleteByIdIn(ids);
        }
        return ids.size();
    }
}
