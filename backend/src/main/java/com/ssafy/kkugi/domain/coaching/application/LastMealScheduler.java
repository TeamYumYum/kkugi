package com.ssafy.kkugi.domain.coaching.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 매분 실행하므로 서버 재시작 뒤에도 오늘의 누락을 채운다(S15P31E101-476 D2). */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "kkugi.coaching.last-meal.batch-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class LastMealScheduler {

    /** 작업 잠금 이름. 서버가 여러 대여도 한 대만 돌린다(S15P31E101-509). */
    static final String LOCK = "coaching.last-meal";

    private final LastMealBatch batch;

    @SchedulerLock(name = LOCK, lockAtMostFor = "PT50S")
    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void everyMinute() {
        try {
            batch.run();
        } catch (RuntimeException e) {
            log.error("마지막 끼니 배치가 실패했다. 다음 실행 때 다시 시도한다.", e);
        }
    }
}
