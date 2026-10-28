package com.ssafy.kkugi.global.event;

import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 커밋 뒤 이벤트 핸들러가 비동기로 돌게 된 뒤(S15P31E101-156), 결과를 확인하는 테스트가 핸들러를 기다리게 한다. 핸들러가 다른 이벤트를 다시 발행하는 사슬(운동
 * 저장 → 판정 → 스트릭)도 끝까지 기다린다. 넣은 작업 수와 끝난 작업 수가 같아지면 실행기가 비었다고 본다.
 */
public final class EventExecutorIdle {

    private EventExecutorIdle() {}

    public static void waitFor(ThreadPoolTaskExecutor eventExecutor) {
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(20))
                .until(() -> pool.getTaskCount() == pool.getCompletedTaskCount());
    }
}
