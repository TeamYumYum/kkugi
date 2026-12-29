package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimResult;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.context.LifecycleProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * AI 루틴 추천 작업을 집어 실행하는 워커(S15P31E101-807 플랜 결정 6·11). 같은 Spring 이미지 안의 별도 실행기이고 설정 {@code
 * kkugi.worker.ai-routine.enabled}로 켜고 끈다.
 *
 * <p>주기 조회와 등록 신호 둘 다로 깨어난다. 조회는 한 스레드에서만 돌아 겹치지 않는다. 실행기의 빈 자리만큼만 짧은 트랜잭션으로 집고, 집은 작업은 실행기에서
 * {@link AiRoutineRecommendationJobRunner}가 실행한다. 조회할 때 대기 작업 수와 가장 오래 기다린 시간을 지표에 갱신한다.
 *
 * <p>컨텍스트가 닫히면 새로 집지 않는다. 진행 중 작업을 {@code shutdown-grace}까지 기다리고, 그 뒤에도 남은 작업은 임대 토큰 조건으로 대기로 돌린다.
 * 종료와 실행기 거부로 돌린 작업은 시도를 세지 않는다. 그러면 다른 인스턴스가 임대 만료를 기다리지 않고 바로 집는다. 대기로 돌린 뒤 늦게 끝난 실행은 임대를 잃어 결과가
 * 버려진다.
 *
 * <p>종료는 웹 서버 graceful shutdown과 같은 phase에서 비동기({@link #stop(Runnable)})로 한다. phase가 다르면 Spring이 두
 * 대기를 직렬로 이어 최대 두 대기의 합만큼 걸리고, 그 사이 배포 도구의 강제 종료에 걸린다(S15P31E101-807 플랜 7장 2026-11-28). 대기가 phase
 * 상한 안에 끝나야 DataSource가 닫히기 전에 release가 끝나므로, {@code shutdown-grace}가 {@code
 * spring.lifecycle.timeout-per-shutdown-phase}보다 작지 않으면 기동을 실패시킨다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.worker.ai-routine.enabled",
        havingValue = "true",
        matchIfMissing = true)
@EnableConfigurationProperties(AiRoutineRecommendationWorkerProperties.class)
public class AiRoutineRecommendationWorker
        implements SmartLifecycle, AiRoutineRecommendationWakeup {

    /**
     * 웹 서버 graceful shutdown과 같은 phase. 값은 Spring Boot 4.0.8의 {@code
     * WebServerApplicationContext.GRACEFUL_SHUTDOWN_PHASE}(= {@code
     * WebServerGracefulShutdownLifecycle.SMART_LIFECYCLE_PHASE})에서 가져왔다. application 계층이 웹 서버 클래스에
     * 의존하지 않도록 상수로 두고, 같은 값인지는 테스트가 본다.
     */
    static final int PHASE = SmartLifecycle.DEFAULT_PHASE - 1024;

    private final AiRoutineRecommendationJobLeaseRepository leases;
    private final AiRoutineRecommendationJobRepository jobs;
    private final AiRoutineRecommendationJobRunner runner;
    private final AiRoutineRecommendationEngine engine;
    private final AiRoutineRecommendationJobMetrics metrics;
    private final AiRoutinePassService passes;
    private final AiRoutineRecommendationWorkerProperties properties;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    /** 실행 중인 작업과 그 임대 토큰. 종료 때 남은 작업을 대기로 돌린다. */
    private final Map<Long, String> inFlight = new ConcurrentHashMap<>();

    private final AtomicBoolean wakeQueued = new AtomicBoolean();

    /** 새로 집는지. 종료를 시작하면 곧바로 내린다. */
    private volatile boolean accepting;

    /** lifecycle 상태. 진행 중 작업의 대기와 release까지 끝나야 내린다. */
    private volatile boolean running;

    private ScheduledExecutorService poller;
    private ExecutorService executor;

    public AiRoutineRecommendationWorker(
            AiRoutineRecommendationJobLeaseRepository leases,
            AiRoutineRecommendationJobRepository jobs,
            AiRoutineRecommendationJobRunner runner,
            AiRoutineRecommendationEngine engine,
            AiRoutineRecommendationJobMetrics metrics,
            AiRoutinePassService passes,
            AiRoutineRecommendationWorkerProperties properties,
            LifecycleProperties lifecycle,
            PlatformTransactionManager transactionManager) {
        Duration phaseTimeout = lifecycle.getTimeoutPerShutdownPhase();
        if (properties.shutdownGrace().compareTo(phaseTimeout) >= 0) {
            throw new IllegalStateException(
                    "kkugi.worker.ai-routine.shutdown-grace("
                            + properties.shutdownGrace()
                            + ")는 spring.lifecycle.timeout-per-shutdown-phase("
                            + phaseTimeout
                            + ")보다 작아야 한다. 같거나 크면 종료 phase가 먼저 끝나 release 전에 DataSource가 닫힌다");
        }
        this.leases = leases;
        this.jobs = jobs;
        this.runner = runner;
        this.engine = engine;
        this.metrics = metrics;
        this.passes = passes;
        this.properties = properties;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        AtomicInteger workerNumber = new AtomicInteger();
        poller = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "ai-routine-poller"));
        executor =
                Executors.newFixedThreadPool(
                        properties.executorSize(),
                        r -> daemon(r, "ai-routine-worker-" + workerNumber.incrementAndGet()));
        running = true;
        accepting = true;
        poller.scheduleWithFixedDelay(
                this::pollSafely, 0, properties.pollInterval().toMillis(), TimeUnit.MILLISECONDS);
        log.info(
                "AI 루틴 추천 워커를 시작했다. executorSize={}, lease={}, pollInterval={}",
                properties.executorSize(),
                properties.lease(),
                properties.pollInterval());
    }

    /** 등록 신호. 조회 스레드에 한 번만 쌓고 곧바로 돌아온다. */
    @Override
    public void wake() {
        ScheduledExecutorService current = poller;
        if (!accepting || current == null || !wakeQueued.compareAndSet(false, true)) {
            return;
        }
        try {
            current.execute(
                    () -> {
                        wakeQueued.set(false);
                        pollSafely();
                    });
        } catch (RejectedExecutionException e) {
            wakeQueued.set(false);
        }
    }

    private void pollSafely() {
        try {
            poll();
        } catch (RuntimeException e) {
            log.error("AI 루틴 추천 작업을 집지 못했다. 다음 조회 때 다시 시도한다.", e);
        }
    }

    /** 지표를 갱신하고, 실행기의 빈 자리만큼 집어 넘긴다. 넘긴 작업 수를 돌려준다. 조회 스레드에서만 부른다. */
    int poll() {
        refreshBacklog();
        int free = properties.executorSize() - inFlight.size();
        if (!accepting || free <= 0) {
            return 0;
        }
        ClaimResult result =
                writeTx.execute(
                        status -> {
                            ClaimResult claimed =
                                    leases.claim(free, properties.lease(), engine.now());
                            // 시도를 다해 실패로 끝낸 작업의 이용권을 같은 트랜잭션에서 돌려준다(ADR-0038)
                            claimed.exhaustedIds().forEach(passes::restore);
                            return claimed;
                        });
        if (result == null) {
            return 0;
        }
        for (Long exhausted : result.exhaustedIds()) {
            log.info("AI 루틴 추천 작업이 시도를 다해 실패로 끝났다. jobId={}", exhausted);
            metrics.failed(AiRoutineRecommendationJob.UNAVAILABLE);
        }
        int submitted = 0;
        for (ClaimedJob job : result.claimed()) {
            if (job.resumed()) {
                log.info(
                        "임대가 끝난 AI 루틴 추천 작업을 이어받았다. jobId={}, attempts={}",
                        job.id(),
                        job.attempts());
                metrics.resumed();
            }
            inFlight.put(job.id(), job.leaseToken());
            try {
                executor.execute(
                        () -> {
                            try {
                                runner.run(job);
                            } finally {
                                inFlight.remove(job.id());
                            }
                        });
                submitted++;
            } catch (RejectedExecutionException e) {
                // 종료 중이다. 다른 인스턴스가 바로 집게 대기로 돌린다
                inFlight.remove(job.id());
                release(job.id(), job.leaseToken());
            }
        }
        return submitted;
    }

    private void refreshBacklog() {
        LocalDateTime now = engine.now();
        long[] backlog =
                readTx.execute(
                        status ->
                                new long[] {
                                    jobs.countByStatus(AiRoutineRecommendationJobStatus.PENDING),
                                    jobs.findOldestCreatedAt(
                                                    AiRoutineRecommendationJobStatus.PENDING)
                                            .map(
                                                    created ->
                                                            Math.max(
                                                                    0,
                                                                    Duration.between(created, now)
                                                                            .toSeconds()))
                                            .orElse(0L)
                                });
        if (backlog != null) {
            metrics.backlog(backlog[0], backlog[1]);
        }
    }

    /** 동기 종료. 비동기 종료와 같은 절차를 끝까지 기다린다. */
    @Override
    public void stop() {
        ExecutorService current = beginStop();
        if (current == null) {
            return;
        }
        drain(current);
    }

    /**
     * 비동기 종료. 새로 집기를 곧바로 멈추고 돌아온다. 진행 중 작업의 대기와 release는 별도 스레드에서 하고, 끝나면 {@link #isRunning()}을 내린
     * 뒤 {@code callback}을 부른다. 같은 phase의 웹 서버 graceful shutdown과 나란히 흐른다.
     */
    @Override
    public void stop(Runnable callback) {
        ExecutorService current;
        try {
            current = beginStop();
        } catch (RuntimeException e) {
            running = false;
            callback.run();
            throw e;
        }
        if (current == null) {
            callback.run();
            return;
        }
        Thread shutdown =
                new Thread(
                        () -> {
                            try {
                                drain(current);
                            } finally {
                                callback.run();
                            }
                        },
                        "ai-routine-shutdown");
        shutdown.setDaemon(true);
        shutdown.start();
    }

    /** 새로 집기를 멈추고 실행기를 닫는다. 이미 멈췄으면 {@code null}이다. */
    private synchronized ExecutorService beginStop() {
        if (!running || !accepting) {
            return null;
        }
        accepting = false;
        poller.shutdownNow();
        executor.shutdown();
        return executor;
    }

    /**
     * 진행 중 작업을 {@code shutdown-grace}까지 기다리고, 남은 작업을 release한다. 무슨 일이 있어도 끝에 {@code running}을 내린다.
     */
    private void drain(ExecutorService current) {
        try {
            if (!current.awaitTermination(
                    properties.shutdownGrace().toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn(
                        "AI 루틴 추천 워커가 {} 안에 끝내지 못한 작업 {}건을 대기로 돌린다.",
                        properties.shutdownGrace(),
                        inFlight.size());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            inFlight.forEach(this::release);
            current.shutdownNow();
        } finally {
            running = false;
        }
    }

    /** 서버 사정으로 끊긴 시도라 시도를 세지 않고 대기로 돌린다(플랜 7장 2026-11-28). */
    private void release(Long jobId, String leaseToken) {
        try {
            writeTx.execute(status -> leases.releaseUncounted(jobId, leaseToken));
        } catch (RuntimeException e) {
            // 임대가 끝나면 다른 워커가 이어받는다
            log.warn("AI 루틴 추천 작업을 대기로 돌리지 못했다. jobId={}", jobId, e);
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }

    private static Thread daemon(Runnable runnable, String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
