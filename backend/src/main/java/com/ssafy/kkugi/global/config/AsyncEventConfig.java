package com.ssafy.kkugi.global.config;

import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ThreadPoolExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 커밋 뒤 이벤트 핸들러를 요청 스레드가 아닌 이벤트 전용 스레드에서 돌린다(S15P31E101-156, ADR-0008 결과 절).
 *
 * <p>{@code @TransactionalEventListener(AFTER_COMMIT)} 콜백은 발행한 쪽이 DB 연결을 반납하기 전에 같은 스레드에서 돈다. 핸들러가
 * 새 트랜잭션을 열면 연결을 쥔 채 두 번째 연결을 기다리게 되고, 동시 요청이 연결 풀(10개)을 채우면 모두가 서로를 기다리다 실패한다. 핸들러를 이 실행기로 넘기면 발행한
 * 쪽은 연결을 바로 반납하고, 핸들러는 연결을 하나씩만 쓴다.
 *
 * <p>스레드 수가 이벤트 처리가 동시에 쥘 수 있는 연결 수의 상한이다. 4개면 요청 몫으로 6개가 남는다. Kafka를 켠 서버에서는 소비자 셋과 전송 스레드 하나가 더해져
 * 최대 8개다(ADR-0036). 대기열은 500개이며, 자정 판정처럼 한 스레드가 넣고 네 스레드가 꺼내는 경우에는 거의 쌓이지 않는다. 대기열이 꽉 차면 넣은 스레드가 넘긴
 * 작업을 직접 실행한다. 이 실행기에 일을 넘기는 곳은 내구 이벤트의 전달뿐이고, 그 전달은 요청 스레드에서 핸들러를 부르지 않고 릴레이에 맡긴다. 그래서 요청 스레드가 연결을
 * 쥔 채 두 번째 연결을 기다리지 않는다. 종료할 때는 대기열을 비우되 Docker 강제 종료(10초) 전에 끝나도록 8초까지만 기다린다.
 *
 * <p>핸들러에 {@code @Async}를 붙여 이 실행기로 보내지 않는다. 대기열이 꽉 차면 핸들러가 요청 스레드에서 돌아 연결 풀이 고갈된다(ADR-0036).
 * {@code EventExecutorSaturationTest}가 막는다.
 *
 * <p>{@code @DurableEventHandler}로 표시한 핸들러는 발행 기록이 남아 릴레이가 다시 전달한다(ADR-0035).
 */
@Slf4j
@Configuration
@EnableAsync
public class AsyncEventConfig {

    /** 커밋 직후의 내구 이벤트 전달이 쓰는 실행기 이름. */
    public static final String EVENT_EXECUTOR = "eventExecutor";

    public static final String RELAY_EXECUTOR = "eventRecoveryExecutor";
    public static final String RELAY_ISOLATED_PROPERTY = "kkugi.event.publication.relay-isolated";

    static final int THREADS = 4;
    static final int RECOVERY_THREADS = 2;
    static final int RECOVERY_QUEUE_CAPACITY = 200;
    static final int QUEUE_CAPACITY = 500;
    static final int AWAIT_TERMINATION_SECONDS = 8;
    public static final String THREAD_NAME_PREFIX = "event-";
    public static final String RECOVERY_THREAD_NAME_PREFIX = THREAD_NAME_PREFIX + "recovery-";

    @Bean(EVENT_EXECUTOR)
    ThreadPoolTaskExecutor eventExecutor(
            @Value("${" + RELAY_ISOLATED_PROPERTY + ":true}") String isolation) {
        boolean isolated = "true".equalsIgnoreCase(isolation);
        int threads = isolated ? THREADS - RECOVERY_THREADS : THREADS;
        int queueCapacity = isolated ? QUEUE_CAPACITY - RECOVERY_QUEUE_CAPACITY : QUEUE_CAPACITY;
        return executor(threads, queueCapacity, THREAD_NAME_PREFIX, new WarnAndCallerRuns());
    }

    @Bean(RELAY_EXECUTOR)
    @ConditionalOnProperty(
            name = RELAY_ISOLATED_PROPERTY,
            havingValue = "true",
            matchIfMissing = true)
    ThreadPoolTaskExecutor eventRecoveryExecutor() {
        // 거절된 복구 작업의 발행 기록은 DB에 남는다.
        return executor(
                RECOVERY_THREADS,
                RECOVERY_QUEUE_CAPACITY,
                RECOVERY_THREAD_NAME_PREFIX,
                new ThreadPoolExecutor.AbortPolicy());
    }

    private ThreadPoolTaskExecutor executor(
            int threads,
            int queueCapacity,
            String threadNamePrefix,
            RejectedExecutionHandler rejectionHandler) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        // core와 max가 다르면 대기열이 꽉 찬 뒤에야 스레드가 늘어 연결 상한을 예측하기 어렵다
        executor.setCorePoolSize(threads);
        executor.setMaxPoolSize(threads);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setRejectedExecutionHandler(rejectionHandler);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(AWAIT_TERMINATION_SECONDS);
        return executor;
    }

    /**
     * 대기열이 꽉 찼음을 남기고, 넣은 스레드가 직접 실행한다. JDK {@code CallerRunsPolicy}는 종료 중이면 작업을 버리지만, 여기서는 종료 중에도
     * 직접 실행한다. 내구 핸들러의 전달은 릴레이가 다시 전달한다(S15P31E101-816, {@code
     * docs/design/in-memory-work-loss.md}). 종료 중의 동작을 바꿀지는 S15P31E101-817에서 판단한다.
     */
    static final class WarnAndCallerRuns extends ThreadPoolExecutor.CallerRunsPolicy {

        @Override
        public void rejectedExecution(Runnable task, ThreadPoolExecutor executor) {
            if (executor.isShutdown()) {
                log.warn("이벤트 실행기가 종료 중이라 넣은 스레드가 직접 실행한다.");
            } else {
                log.warn(
                        "이벤트 대기열이 꽉 차서 넣은 스레드가 직접 실행한다. queued={}, active={}",
                        executor.getQueue().size(),
                        executor.getActiveCount());
            }
            task.run();
        }
    }
}
