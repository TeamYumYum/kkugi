package com.ssafy.kkugi.global.event;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.domain.PageRequest;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionOperations;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토픽 앞으로 쓴 발행 기록을 묶어서 Kafka로 보낸다(ADR-0039).
 *
 * <p>전용 스레드 하나가 보낸다. 요청 스레드는 커밋한 뒤 {@link #signal()}로 깨우기만 하므로, 브로커가 멈춰도 요청은 기다리지 않는다. 이벤트 실행기도 쓰지
 * 않으므로 브로커가 멈춰도 뱃지 같은 다른 내구 이벤트의 전달이 늦어지지 않는다.
 *
 * <p>한 회차는 네 단계다. 차례가 된 줄을 최대 {@value #BATCH_SIZE}줄 차지해 {@link #LEASE}만큼 미루고 커밋한다. 한꺼번에 보낸다. 브로커의
 * 확인을 모두 기다린다. 확인받은 줄만 처리됨으로 표시한다. 브로커를 기다리는 동안 DB 연결과 행 잠금을 쥐지 않는다.
 *
 * <p>서버가 도중에 꺼지면 차지한 줄은 {@link #LEASE} 뒤에 다시 차례가 된다. 이미 들어간 이벤트가 다시 들어갈 수 있으므로 핸들러는 멱등해야
 * 한다(ADR-0008). 브로커에 닿지 못한 것은 이벤트의 잘못이 아니므로 시도 횟수를 세지 않고, 브로커가 돌아올 때까지 멈추지 않는다.
 *
 * <p>본문을 읽을 수 없는 줄은 다시 보내도 결과가 같다. 그래서 차지할 때 골라내 멈추고 오류 로그와 지표를 남긴다. 멈춘 줄은 릴레이가 멈춘 줄과 같은 방법으로
 * 되살린다(ADR-0035).
 */
@Slf4j
class KafkaOutboxPublisher implements SmartLifecycle {

    static final int BATCH_SIZE = 500;
    static final Duration LEASE = Duration.ofSeconds(10);

    /** 신호를 놓친 줄과 다른 서버가 남긴 줄을 찾는 주기다. */
    private static final Duration POLL_INTERVAL = Duration.ofSeconds(1);

    /** 브로커에 닿지 못했을 때 다시 해 보기까지의 간격이다. */
    private static final Duration PAUSE_ON_FAILURE = Duration.ofSeconds(3);

    /** 확인을 기다리는 상한이다. 생산자의 전송 제한(3초)보다 길고 {@link #LEASE}보다 짧다. */
    private static final Duration ACK_TIMEOUT = Duration.ofSeconds(5);

    private static final long STOP_TIMEOUT_MS = 8_000;

    private final DurableEventHandlerRegistry registry;
    private final EventPublicationRepository repository;
    private final EventPublicationTime time;
    private final TransactionOperations transactions;
    private final KafkaOperations<String, String> kafka;
    private final Runnable createTopics;
    private final MeterRegistry meters;
    private final JsonMapper payloads = JsonMapper.builder().build();

    private final Semaphore wakeUp = new Semaphore(0);
    private volatile boolean running;
    private volatile Thread worker;
    private boolean topicsReady;
    private boolean broken;

    /**
     * @param createTopics 토픽이 없으면 만든다. 브로커에 닿지 못하면 예외를 던진다
     */
    KafkaOutboxPublisher(
            DurableEventHandlerRegistry registry,
            EventPublicationRepository repository,
            EventPublicationTime time,
            PlatformTransactionManager transactionManager,
            KafkaOperations<String, String> kafka,
            Runnable createTopics,
            MeterRegistry meters) {
        this.registry = registry;
        this.repository = repository;
        this.time = time;
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        // MySQL의 기본 격리 수준(REPEATABLE READ)에서는 SKIP LOCKED도 줄 사이의 간격을 잠근다. 서버 둘이 서로의 간격에 차례를 미룬 줄을
        // 넣으려다
        // 데드락이 나고, 새 발행 기록을 넣는 요청도 기다린다
        template.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.transactions = template;
        this.kafka = kafka;
        this.createTopics = createTopics;
        this.meters = meters;
    }

    /** 보낼 줄이 생겼음을 알린다. 기다리지 않는다. */
    void signal() {
        if (wakeUp.availablePermits() == 0) {
            wakeUp.release();
        }
    }

    @Override
    public synchronized void start() {
        if (running) {
            return;
        }
        running = true;
        worker = Thread.ofPlatform().name("kafka-outbox").daemon(true).start(this::run);
    }

    private void run() {
        while (running) {
            try {
                boolean full = publishBatch() == BATCH_SIZE;
                if (broken) {
                    broken = false;
                    log.info("발행 기록을 다시 Kafka로 보낸다.");
                }
                if (!full) {
                    // 여러 번 깨워도 한 회차가 모두 가져가므로 신호를 합친다
                    wakeUp.tryAcquire(POLL_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
                    wakeUp.drainPermits();
                }
            } catch (InterruptedException e) {
                return;
            } catch (Exception e) {
                if (!broken) {
                    broken = true;
                    log.warn("발행 기록을 Kafka로 보내지 못했다. 돌아올 때까지 다시 보낸다.", e);
                }
                try {
                    Thread.sleep(PAUSE_ON_FAILURE);
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
    }

    /** 한 회차를 보내고 차지한 줄 수를 돌려준다. 하나라도 확인받지 못하면 나머지를 표시한 뒤 예외를 던진다. */
    int publishBatch() throws Exception {
        if (!topicsReady) {
            createTopics.run();
            topicsReady = true;
        }
        List<EventPublication> due =
                Objects.requireNonNull(transactions.execute(status -> claim()));
        List<EventPublication> claimed = due.stream().filter(p -> !p.isStopped()).toList();
        List<CompletableFuture<?>> sends = new ArrayList<>(claimed.size());
        for (EventPublication publication : claimed) {
            CompletableFuture<?> send = send(publication);
            sends.add(send);
            if (send.isCompletedExceptionally()) {
                // 생산자가 토픽 정보를 잃은 채 브로커가 멈추면 한 건마다 max.block(1초)을 기다린다. 나머지는 다음 회차로 넘긴다
                break;
            }
        }
        Exception failure = awaitAll(sends);
        List<EventPublication> sent = new ArrayList<>(claimed.size());
        for (int i = 0; i < sends.size(); i++) {
            CompletableFuture<?> send = sends.get(i);
            if (send.isDone() && !send.isCompletedExceptionally()) {
                sent.add(claimed.get(i));
            }
        }
        if (!sent.isEmpty()) {
            markSent(sent);
        }
        if (failure != null) {
            // 브로커가 디스크를 잃고 새로 떴으면 토픽부터 다시 만들어야 한다
            topicsReady = false;
            throw failure;
        }
        return due.size();
    }

    private List<EventPublication> claim() {
        LocalDateTime now = time.now();
        List<EventPublication> due =
                repository.lockDueForTopics(
                        registry.routeIds(), now, PageRequest.of(0, BATCH_SIZE));
        due.forEach(this::stopIfUnreadable);
        List<EventPublication> sendable = due.stream().filter(p -> !p.isStopped()).toList();
        if (!sendable.isEmpty()) {
            repository.postpone(ids(sendable), now.plus(LEASE));
        }
        return due;
    }

    private CompletableFuture<?> send(EventPublication publication) {
        EventRoute route = registry.route(publication.getHandlerId());
        try {
            return kafka.send(route.topic(), keyOf(route, publication), publication.getPayload());
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    private void stopIfUnreadable(EventPublication publication) {
        try {
            keyOf(registry.route(publication.getHandlerId()), publication);
        } catch (RuntimeException e) {
            publication.stop();
            log.error(
                    "발행 기록의 본문을 읽을 수 없어 전달을 멈춘다. handler={}, publicationId={}",
                    publication.getHandlerId(),
                    publication.getId(),
                    e);
            meters.counter(
                            EventPublicationDelivery.EXHAUSTED_METRIC,
                            "handler",
                            publication.getHandlerId())
                    .increment();
        }
    }

    private String keyOf(EventRoute route, EventPublication publication) {
        return route.keyOf(payloads.readValue(publication.getPayload(), route.eventType()));
    }

    private static Exception awaitAll(List<CompletableFuture<?>> sends)
            throws InterruptedException {
        try {
            CompletableFuture.allOf(sends.toArray(CompletableFuture[]::new))
                    .get(ACK_TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
            return null;
        } catch (ExecutionException | TimeoutException e) {
            return e;
        }
    }

    private void markSent(List<EventPublication> sent) {
        LocalDateTime now = time.now();
        transactions.executeWithoutResult(status -> repository.markProcessed(ids(sent), now));
        for (EventPublication publication : sent) {
            Timer.builder(EventPublicationDelivery.LATENCY_METRIC)
                    .tag("handler", publication.getHandlerId())
                    .register(meters)
                    .record(Duration.between(publication.getCreatedAt(), now));
        }
    }

    private static List<Long> ids(List<EventPublication> publications) {
        return publications.stream().map(EventPublication::getId).toList();
    }

    /** 소비자의 종료와 겹쳐 기다리도록 바로 돌아온다. */
    @Override
    public void stop(Runnable callback) {
        Thread.ofPlatform()
                .name("kafka-outbox-stop")
                .start(
                        () -> {
                            stop();
                            callback.run();
                        });
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            return;
        }
        running = false;
        signal();
        try {
            worker.join(STOP_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
