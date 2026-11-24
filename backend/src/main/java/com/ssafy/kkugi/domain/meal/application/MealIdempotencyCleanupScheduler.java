package com.ssafy.kkugi.domain.meal.application;

import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 만료된 식사 멱등 키 정리를 매일 04:45(한국 시간)에 한 번 돌린다. 발행 기록 정리(04:40)와 겹치지 않게 다섯 분 뒤에 둔다.
 *
 * <p>설정 {@code kkugi.meal.idempotency.cleanup-enabled}(기본 켜짐)로 끌 수 있다. 테스트 설정은 끄고, 테스트는 {@link
 * MealIdempotencyCleanup}을 직접 부른다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.meal.idempotency.cleanup-enabled",
        havingValue = "true",
        matchIfMissing = true)
class MealIdempotencyCleanupScheduler {

    static final String LOCK = "mealIdempotencyCleanup";

    private final MealIdempotencyCleanup cleanup;

    MealIdempotencyCleanupScheduler(MealIdempotencyCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(cron = "0 45 4 * * *", zone = "Asia/Seoul")
    @SchedulerLock(name = LOCK)
    public void daily() {
        try {
            cleanup.cleanUp();
        } catch (RuntimeException e) {
            log.error("식사 멱등 키 정리가 실패했다. 다음 날 다시 시도한다.", e);
        }
    }
}
