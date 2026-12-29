package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobRunner.Outcome;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimResult;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.context.LifecycleProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 워커 종료가 웹 서버 graceful shutdown과 같은 phase에서 비동기로 흐르는지 본다(S15P31E101-807 플랜 7장 2026-11-28). 시간에 기대는
 * 순서는 짧은 grace와 latch로 맞춘다.
 */
class AiRoutineRecommendationWorkerShutdownTest {

    private static final long JOB_ID = 7L;
    private static final String TOKEN = "lease-token";
    private static final long WAIT_SECONDS = 5;

    private final AiRoutineRecommendationJobLeaseRepository leases =
            mock(AiRoutineRecommendationJobLeaseRepository.class);
    private final AiRoutineRecommendationJobRepository jobs =
            mock(AiRoutineRecommendationJobRepository.class);
    private final AiRoutineRecommendationJobRunner runner =
            mock(AiRoutineRecommendationJobRunner.class);
    private final AiRoutineRecommendationEngine engine = mock(AiRoutineRecommendationEngine.class);
    private final AiRoutinePassService passes = mock(AiRoutinePassService.class);
    private final AiRoutineRecommendationJobMetrics metrics =
            mock(AiRoutineRecommendationJobMetrics.class);
    private final PlatformTransactionManager transactionManager =
            mock(PlatformTransactionManager.class);

    /** 실행이 시작됐다는 신호와, 실행을 끝내도 된다는 신호. */
    private final CountDownLatch runStarted = new CountDownLatch(1);

    private final CountDownLatch finishRun = new CountDownLatch(1);
    private final CountDownLatch callbackCalled = new CountDownLatch(1);

    private AiRoutineRecommendationWorker worker;

    @BeforeEach
    void setUp() {
        given(engine.now()).willReturn(LocalDateTime.of(2026, 11, 28, 12, 0));
    }

    @AfterEach
    void tearDown() {
        finishRun.countDown();
        if (worker != null) {
            worker.stop();
        }
    }

    @Test
    void phase는_웹_서버_graceful_shutdown과_같다() {
        assertThat(AiRoutineRecommendationWorker.PHASE)
                .isEqualTo(WebServerApplicationContext.GRACEFUL_SHUTDOWN_PHASE);
        assertThat(worker(Duration.ofSeconds(1)).getPhase())
                .isEqualTo(WebServerApplicationContext.GRACEFUL_SHUTDOWN_PHASE);
    }

    @Test
    void 진행_중_작업이_없으면_곧바로_callback을_부른다() throws Exception {
        given(leases.claim(anyInt(), any(), any()))
                .willReturn(new ClaimResult(List.of(), List.of()));
        worker = worker(Duration.ofSeconds(20));
        worker.start();
        AtomicBoolean runningAtCallback = new AtomicBoolean(true);

        worker.stop(
                () -> {
                    runningAtCallback.set(worker.isRunning());
                    callbackCalled.countDown();
                });

        // grace 20s보다 훨씬 짧은 시간 안에 불린다
        assertThat(callbackCalled.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(runningAtCallback).isFalse();
        verify(leases, never()).release(anyLong(), anyString());
        verify(leases, never()).releaseUncounted(anyLong(), anyString());
    }

    @Test
    void 작업이_grace_안에_끝나면_release하지_않고_callback을_부른다() throws Exception {
        claimOneBlockingJob();
        worker = worker(Duration.ofSeconds(20));
        worker.start();
        assertThat(runStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        AtomicBoolean runningAtCallback = new AtomicBoolean(true);

        worker.stop(
                () -> {
                    runningAtCallback.set(worker.isRunning());
                    callbackCalled.countDown();
                });

        // 실행이 아직 막혀 있는데 stop(callback)이 돌아왔다. 새로 집지 않지만 lifecycle은 아직 멈추지 않았다
        assertThat(callbackCalled.getCount()).isEqualTo(1);
        assertThat(worker.isRunning()).isTrue();

        finishRun.countDown();

        assertThat(callbackCalled.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(runningAtCallback).isFalse();
        verify(leases, never()).release(anyLong(), anyString());
        verify(leases, never()).releaseUncounted(anyLong(), anyString());
    }

    @Test
    void 작업이_grace를_넘기면_release한_뒤_callback을_부른다() throws Exception {
        claimOneBlockingJob();
        AtomicBoolean releasedBeforeCallback = new AtomicBoolean();
        CountDownLatch released = new CountDownLatch(1);
        given(leases.releaseUncounted(JOB_ID, TOKEN))
                .willAnswer(
                        invocation -> {
                            released.countDown();
                            return 1;
                        });
        worker = worker(Duration.ofMillis(300));
        worker.start();
        assertThat(runStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

        worker.stop(
                () -> {
                    releasedBeforeCallback.set(released.getCount() == 0);
                    callbackCalled.countDown();
                });

        // 실행은 끝까지 막혀 있다. grace가 지나 release한다. 서버 사정으로 끊긴 시도라 시도를 세지 않는다
        assertThat(callbackCalled.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        assertThat(releasedBeforeCallback).isTrue();
        verify(leases).releaseUncounted(JOB_ID, TOKEN);
        verify(leases, never()).release(anyLong(), anyString());
        assertThat(worker.isRunning()).isFalse();
    }

    @Test
    void release_중_예외가_나도_callback을_부른다() throws Exception {
        claimOneBlockingJob();
        given(leases.releaseUncounted(JOB_ID, TOKEN)).willThrow(new IllegalStateException("DB 끊김"));
        worker = worker(Duration.ofMillis(300));
        worker.start();
        assertThat(runStarted.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

        worker.stop(callbackCalled::countDown);

        assertThat(callbackCalled.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        verify(leases).releaseUncounted(JOB_ID, TOKEN);
        assertThat(worker.isRunning()).isFalse();
    }

    @Test
    void 실행기가_거부한_작업은_시도를_세지_않고_대기로_돌린다() throws Exception {
        // 집은 직후 종료가 시작돼 실행기가 닫혔다. 집기 응답 안에서 종료를 끝까지 마친 뒤 작업을 돌려주므로 실행기는 반드시 거부한다
        CountDownLatch released = new CountDownLatch(1);
        given(leases.claim(anyInt(), any(), any()))
                .willAnswer(
                        invocation -> {
                            worker.stop(callbackCalled::countDown);
                            // 종료가 조회 스레드(지금 이 스레드)를 interrupt한다. 기다리려면 표시를 지운다
                            Thread.interrupted();
                            assertThat(callbackCalled.await(WAIT_SECONDS, TimeUnit.SECONDS))
                                    .isTrue();
                            return new ClaimResult(
                                    List.of(new ClaimedJob(JOB_ID, 1L, TOKEN, 2, false)),
                                    List.of());
                        });
        given(leases.releaseUncounted(JOB_ID, TOKEN))
                .willAnswer(
                        invocation -> {
                            released.countDown();
                            return 1;
                        });
        worker = worker(Duration.ofSeconds(20));

        worker.start();

        assertThat(released.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        verify(leases).releaseUncounted(JOB_ID, TOKEN);
        verify(leases, never()).release(anyLong(), anyString());
        verify(runner, never()).run(any());
    }

    @Test
    void grace가_phase_상한과_같거나_크면_기동이_실패한다() {
        contextRunner()
                .withPropertyValues(
                        "kkugi.worker.ai-routine.shutdown-grace=30s",
                        "spring.lifecycle.timeout-per-shutdown-phase=30s")
                .run(
                        context ->
                                assertThat(context)
                                        .hasFailed()
                                        .getFailure()
                                        .rootCause()
                                        .isInstanceOf(IllegalStateException.class)
                                        .hasMessageContaining("shutdown-grace(PT30S)")
                                        .hasMessageContaining("timeout-per-shutdown-phase(PT30S)"));
        contextRunner()
                .withPropertyValues(
                        "kkugi.worker.ai-routine.shutdown-grace=40s",
                        "spring.lifecycle.timeout-per-shutdown-phase=30s")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void grace가_phase_상한보다_작으면_기동한다() {
        contextRunner()
                .withPropertyValues(
                        "kkugi.worker.ai-routine.shutdown-grace=20s",
                        "spring.lifecycle.timeout-per-shutdown-phase=30s")
                .run(context -> assertThat(context).hasNotFailed());
    }

    private ApplicationContextRunner contextRunner() {
        return new ApplicationContextRunner()
                .withUserConfiguration(LifecycleConfig.class, AiRoutineRecommendationWorker.class)
                .withBean(AiRoutineRecommendationJobLeaseRepository.class, () -> leases)
                .withBean(AiRoutineRecommendationJobRepository.class, () -> jobs)
                .withBean(AiRoutineRecommendationJobRunner.class, () -> runner)
                .withBean(AiRoutineRecommendationEngine.class, () -> engine)
                .withBean(AiRoutineRecommendationJobMetrics.class, () -> metrics)
                .withBean(AiRoutinePassService.class, () -> passes)
                .withBean(PlatformTransactionManager.class, () -> transactionManager);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(LifecycleProperties.class)
    static class LifecycleConfig {}

    /** 첫 조회에서 작업 하나를 집고, 그 실행은 {@link #finishRun}이 열릴 때까지 막힌다. 다음 조회부터는 집을 것이 없다. */
    private void claimOneBlockingJob() {
        given(leases.claim(anyInt(), any(), any()))
                .willReturn(
                        new ClaimResult(
                                List.of(new ClaimedJob(JOB_ID, 1L, TOKEN, 1, false)), List.of()))
                .willReturn(new ClaimResult(List.of(), List.of()));
        given(runner.run(any()))
                .willAnswer(
                        invocation -> {
                            runStarted.countDown();
                            finishRun.await();
                            return Outcome.SUCCEEDED;
                        });
    }

    private AiRoutineRecommendationWorker worker(Duration shutdownGrace) {
        LifecycleProperties lifecycle = new LifecycleProperties();
        lifecycle.setTimeoutPerShutdownPhase(Duration.ofSeconds(30));
        return new AiRoutineRecommendationWorker(
                leases,
                jobs,
                runner,
                engine,
                metrics,
                passes,
                new AiRoutineRecommendationWorkerProperties(
                        true, 4, Duration.ofSeconds(90), Duration.ofSeconds(60), shutdownGrace),
                lifecycle,
                transactionManager);
    }
}
