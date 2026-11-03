package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.global.properties.LastMealProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 매분 실행하므로 서버 재시작 뒤에도 오늘의 누락을 채운다(S15P31E101-476 D2). */
@Slf4j
@Component
@RequiredArgsConstructor
@EnableConfigurationProperties(LastMealProperties.class)
public class LastMealScheduler {
    private final LastMealBatch batch;

    @Scheduled(cron = "0 * * * * *", zone = "Asia/Seoul")
    public void everyMinute() {
        try {
            batch.run();
        } catch (RuntimeException e) {
            log.error("Last meal operation failed. cause={}", e.getClass().getSimpleName());
        }
    }
}
