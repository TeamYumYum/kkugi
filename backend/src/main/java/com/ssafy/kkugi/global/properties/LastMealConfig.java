package com.ssafy.kkugi.global.properties;

import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** 마지막 끼니 설정과 전용 실행기를 제공한다(S15P31E101-513 D8). */
@Configuration
@EnableConfigurationProperties(LastMealProperties.class)
public class LastMealConfig {
    public static final String REFRESH_EXECUTOR = "lastMealRefreshExecutor";

    /**
     * AI 호출 중에는 연결을 쥐지 않는다. 연결 풀에서 이벤트 실행기에 4개, 다시 추천에 2개를 배정한다. 나머지는 요청 처리에 남긴다(S15P31E101-513
     * D8).
     */
    @Bean(REFRESH_EXECUTOR)
    ThreadPoolTaskExecutor refreshExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("last-meal-refresh-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(8);
        return executor;
    }
}
