package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.time.LocalDate;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-156 T3·T4. 이벤트 실행기의 숫자(설계 결정 4)와, 커밋 뒤 핸들러가 요청 스레드가 아닌 이벤트 스레드에서 도는지 본다.
@SpringBootTest(properties = AsyncEventConfig.RELAY_ISOLATED_PROPERTY + "=false")
class AsyncEventConfigTest {

    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private DurableEventPublisher publisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private GrowthService growthService;

    @AfterEach
    void removePublications() {
        GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, 960_001L);
    }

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

    @Test
    void 복구_격리_모드는_작업자와_대기열_예산을_나눈다() {
        new ApplicationContextRunner()
                .withUserConfiguration(AsyncEventConfig.class)
                .run(
                        context -> {
                            var immediate =
                                    context.getBean(
                                            AsyncEventConfig.EVENT_EXECUTOR,
                                            ThreadPoolTaskExecutor.class);
                            var recovery =
                                    context.getBean(
                                            AsyncEventConfig.RELAY_EXECUTOR,
                                            ThreadPoolTaskExecutor.class);
                            assertThat(immediate.getMaxPoolSize()).isEqualTo(2);
                            assertThat(immediate.getQueueCapacity()).isEqualTo(300);
                            assertThat(recovery.getMaxPoolSize()).isEqualTo(2);
                            assertThat(recovery.getQueueCapacity()).isEqualTo(200);
                            assertThat(recovery.getThreadNamePrefix()).isEqualTo("event-recovery-");
                            assertThat(
                                            recovery.getThreadPoolExecutor()
                                                    .getRejectedExecutionHandler())
                                    .isInstanceOf(ThreadPoolExecutor.AbortPolicy.class);
                        });
    }

    @Test
    void 복구_격리_모드의_다른_불리언_표기는_공유_예산을_유지한다() {
        new ApplicationContextRunner()
                .withUserConfiguration(AsyncEventConfig.class)
                .withPropertyValues(AsyncEventConfig.RELAY_ISOLATED_PROPERTY + "=on")
                .run(
                        context -> {
                            var immediate =
                                    context.getBean(
                                            AsyncEventConfig.EVENT_EXECUTOR,
                                            ThreadPoolTaskExecutor.class);
                            assertThat(immediate.getMaxPoolSize()).isEqualTo(4);
                            assertThat(immediate.getQueueCapacity()).isEqualTo(500);
                            assertThat(context.containsBean(AsyncEventConfig.RELAY_EXECUTOR))
                                    .isFalse();
                        });
    }

    @Test
    void 포화_확인_직후_종료되어도_작업을_호출자가_실행한다() {
        var executor = mock(ThreadPoolExecutor.class);
        when(executor.isShutdown()).thenReturn(false, true);
        when(executor.getQueue()).thenReturn(new LinkedBlockingQueue<>());
        var ran = new AtomicBoolean();

        new AsyncEventConfig.WarnAndCallerRuns().rejectedExecution(() -> ran.set(true), executor);

        assertThat(ran).isTrue();
        verify(executor).isShutdown();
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
                status ->
                        publisher.publish(
                                new MemberOnboarded(960_001L, LocalDate.of(2026, 10, 20))));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(handlerThread.get())
                .startsWith("event-")
                .isNotEqualTo(Thread.currentThread().getName());
    }
}
