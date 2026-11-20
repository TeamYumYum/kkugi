package com.ssafy.kkugi.global.event;

import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 발행 기록 정리를 매일 04:40(한국 시간)에 한 번 돌린다(S15P31E101-792 플랜 D11).
 *
 * <p>잠금은 기본값을 쓴다(최소 30초, 최대 10분, {@code SchedulingConfig}). 하루 한 번 도는 작업이라 최소 잠금이 다음 회차를 막지 않는다.
 * 서버가 여러 대여도 한 대만 돌린다. 건너뛴 회차가 있어도 다음 날 처리한 지 7일이 지난 줄을 모두 지우므로 빠지는 줄이 없다.
 *
 * <p>설정 {@code kkugi.event.publication.cleanup-enabled}(기본 켜짐)로 끌 수 있다. 테스트 설정은 끄고, 테스트는 {@link
 * EventPublicationCleanup}을 직접 부른다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.event.publication.cleanup-enabled",
        havingValue = "true",
        matchIfMissing = true)
class EventPublicationCleanupScheduler {

    static final String LOCK = "eventPublicationCleanup";

    private final EventPublicationCleanup cleanup;

    EventPublicationCleanupScheduler(EventPublicationCleanup cleanup) {
        this.cleanup = cleanup;
    }

    @Scheduled(cron = "0 40 4 * * *", zone = "Asia/Seoul")
    @SchedulerLock(name = LOCK)
    public void daily() {
        try {
            cleanup.cleanUp();
        } catch (RuntimeException e) {
            log.error("발행 기록 정리가 실패했다. 다음 날 다시 시도한다.", e);
        }
    }
}
