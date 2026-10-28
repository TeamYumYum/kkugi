package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDate;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-156 T3·T4. 이벤트 실행기의 숫자(설계 결정 4)와, 커밋 뒤 핸들러가 요청 스레드가 아닌 이벤트 스레드에서 도는지 본다.
@SpringBootTest
class AsyncEventConfigTest {

    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ApplicationEventPublisher publisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoSpyBean private GrowthService growthService;

    @Test
    void 이벤트_실행기_설정() {
        assertThat(eventExecutor.getCorePoolSize()).isEqualTo(4);
        assertThat(eventExecutor.getMaxPoolSize()).isEqualTo(4);
        assertThat(eventExecutor.getQueueCapacity()).isEqualTo(500);
        assertThat(eventExecutor.getThreadNamePrefix()).isEqualTo("event-");
        assertThat(eventExecutor.getThreadPoolExecutor().getRejectedExecutionHandler())
                .isInstanceOf(AsyncEventConfig.WarnAndCallerRuns.class);
        assertThat(ReflectionTestUtils.getField(eventExecutor, "waitForTasksToCompleteOnShutdown"))
                .isEqualTo(true);
        assertThat(ReflectionTestUtils.getField(eventExecutor, "awaitTerminationMillis"))
                .isEqualTo(8_000L);
    }

    // 리뷰 U1. 종료 대기 중 이벤트 스레드가 넣는 연쇄 이벤트를 버리지 않는다
    @Test
    void 종료_중에_거절된_작업도_넣은_스레드가_실행한다() {
        ThreadPoolExecutor stopped =
                new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
        stopped.shutdown();
        AtomicBoolean ran = new AtomicBoolean();

        new AsyncEventConfig.WarnAndCallerRuns().rejectedExecution(() -> ran.set(true), stopped);

        assertThat(ran).isTrue();
    }

    @Test
    void 핸들러는_요청_스레드가_아닌_이벤트_스레드에서_돈다() {
        AtomicReference<String> handlerThread = new AtomicReference<>();
        doAnswer(
                        invocation -> {
                            handlerThread.set(Thread.currentThread().getName());
                            return null;
                        })
                .when(growthService)
                .start(anyLong(), any(LocalDate.class));

        transactionTemplate.executeWithoutResult(
                status -> publisher.publishEvent(new MemberOnboarded(960_001L)));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(handlerThread.get())
                .startsWith("event-")
                .isNotEqualTo(Thread.currentThread().getName());
    }
}
