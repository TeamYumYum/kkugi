package com.ssafy.kkugi.global.event;

import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.FIRST;
import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.SECOND;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.event.DurableEventTestConfig.MovableClock;
import com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-792 T8–T14. 테스트 설정은 릴레이의 정기·시작 실행을 끄므로(relay-enabled: false) 릴레이를 직접 부른다.
// 시각은 MovableClock으로 움직인다. attempts는 "전달을 시작한 횟수"이고, 커밋 직후 전달이 1번째 시도다.
@SpringBootTest
@Import(DurableEventTestConfig.class)
@ExtendWith(OutputCaptureExtension.class)
class EventPublicationRelayTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant T0 = Instant.parse("2026-11-19T03:00:00Z");

    @Autowired private EventPublicationRelay relay;
    @Autowired private DurableEventPublisher publisher;
    @Autowired private EventPublicationRepository repository;
    @Autowired private EventPublicationDelivery delivery;
    @Autowired private DurableEventHandlerRegistry registry;
    @Autowired private RecordingHandlers handlers;
    @Autowired private MovableClock clock;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private MeterRegistry meterRegistry;

    @BeforeEach
    void setUp() {
        clean();
        clock.set(T0);
    }

    @AfterEach
    void tearDown() {
        clean();
        clock.reset();
    }

    private void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
        repository.deleteAllInBatch();
        handlers.reset();
    }

    /** 서버 중단 흉내: 커밋은 되었지만 커밋 직후 전달이 돌지 않은 줄이다. */
    private EventPublication unsentRow(String handlerId, String key) {
        return repository.save(
                EventPublication.record(
                        TestDurableEvent.class.getName(),
                        handlerId,
                        delivery.write(TestDurableEvent.of(key)),
                        now()));
    }

    private void relayAndWait() {
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
    }

    private EventPublication reload(EventPublication row) {
        return repository.findById(row.getId()).orElseThrow();
    }

    private LocalDateTime now() {
        return LocalDateTime.ofInstant(clock.instant(), SEOUL);
    }

    // T8
    @Test
    void relayDeliversUnsentRowOlderThanFiveSecondsAndMarksProcessed() {
        EventPublication row = unsentRow(FIRST, "t8");
        clock.advance(Duration.ofSeconds(5));

        relayAndWait();

        EventPublication after = reload(row);
        assertThat(after.getProcessedAt()).isNotNull();
        assertThat(after.getAttempts()).isEqualTo(2);
        assertThat(handlers.received(FIRST)).containsExactly(TestDurableEvent.of("t8"));
    }

    // T9
    @Test
    void relaySkipsRowYoungerThanFiveSeconds() {
        EventPublication row = unsentRow(FIRST, "t9");
        clock.advance(Duration.ofMillis(4_999));

        relayAndWait();

        EventPublication after = reload(row);
        assertThat(after.getProcessedAt()).isNull();
        assertThat(after.getAttempts()).isEqualTo(1);
        assertThat(handlers.received(FIRST)).isEmpty();
    }

    // T10: attempts는 전달을 시작한 횟수다. 처음 전달(1번째)부터 다섯 번째 시도까지 모두 실패하면, 다섯 번째 실패에서 줄을 멈춘다
    @Test
    void failingHandlerBacksOffAndStopsAfterFifthAttemptFails(CapturedOutput output) {
        handlers.failing.put(FIRST, true);
        double exhaustedBefore = exhaustedCount(FIRST);
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> publisher.publish(TestDurableEvent.of("t10")));
        EventExecutorIdle.waitFor(eventExecutor);
        EventPublication row =
                repository.findAll().stream()
                        .filter(p -> p.getHandlerId().equals(FIRST))
                        .findFirst()
                        .orElseThrow();
        // 1번째 시도(커밋 직후 전달)가 실패했다. 다음 시도는 5초 뒤다
        assertThat(row.getAttempts()).isEqualTo(1);
        assertThat(row.getNextAttemptAt()).isEqualTo(now().plusSeconds(5));

        // n번째 시도가 실패한 뒤 (n+1)번째 시도까지의 간격: 5초, 30초, 5분, 30분
        List<Duration> gaps =
                List.of(
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(30),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(30));
        for (int attempt = 2; attempt <= 4; attempt++) {
            clock.advance(gaps.get(attempt - 2));
            relayAndWait();
            EventPublication after = reload(row);
            assertThat(after.getAttempts()).isEqualTo(attempt);
            assertThat(after.getProcessedAt()).isNull();
            assertThat(after.getNextAttemptAt()).isEqualTo(now().plus(gaps.get(attempt - 1)));
            assertThat(exhaustedCount(FIRST)).isEqualTo(exhaustedBefore);
        }

        // 다섯 번째 시도가 실패하면 멈춘다
        clock.advance(gaps.get(3));
        relayAndWait();
        EventPublication stopped = reload(row);
        assertThat(stopped.getAttempts()).isEqualTo(5);
        assertThat(stopped.getNextAttemptAt()).isNull();
        assertThat(stopped.getProcessedAt()).isNull();
        assertThat(exhaustedCount(FIRST)).isEqualTo(exhaustedBefore + 1);
        assertThat(output.getOut())
                .contains("\"level\":\"ERROR\"")
                .contains("handler=test.first, publicationId=" + row.getId() + ", attempts=5");
        assertThat(handlers.received(FIRST)).hasSize(5);

        // 멈춘 줄은 이후 회차에 집지 않는다
        clock.advance(Duration.ofDays(1));
        relayAndWait();
        assertThat(handlers.received(FIRST)).hasSize(5);
        assertThat(reload(row).getAttempts()).isEqualTo(5);
        // 같은 이벤트를 듣는 다른 핸들러는 처음 전달에서 처리되었다
        assertThat(handlers.received(SECOND)).hasSize(1);
    }

    // T10: 다섯 번째 시도를 차지한 뒤 결과를 남기기 전에 서버가 꺼졌으면, 다시 집혔을 때 전달하지 않고 멈춘다
    @Test
    void rowPickedAgainAfterFifthAttemptIsStoppedWithoutDelivery() {
        EventPublication row = unsentRow(FIRST, "t10-crash");
        // 2번째에서 5번째 시도를 차지만 하고 전달하지 않는다(서버 중단 흉내)
        for (int i = 0; i < 4; i++) {
            clock.advance(Duration.ofMinutes(31));
            new TransactionTemplate(transactionManager)
                    .executeWithoutResult(
                            status -> repository.findById(row.getId()).orElseThrow().claim(now()));
        }
        assertThat(reload(row).getAttempts()).isEqualTo(5);
        double exhaustedBefore = exhaustedCount(FIRST);
        clock.advance(Duration.ofMinutes(31));

        relayAndWait();

        assertThat(reload(row).getNextAttemptAt()).isNull();
        assertThat(handlers.received(FIRST)).isEmpty();
        assertThat(exhaustedCount(FIRST)).isEqualTo(exhaustedBefore + 1);
    }

    // T11
    @Test
    void relayRunTwiceAtSameTimeDeliversRowOnce() {
        EventPublication row = unsentRow(FIRST, "t11");
        clock.advance(Duration.ofSeconds(6));

        relay.relay();
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(handlers.received(FIRST)).hasSize(1);
        assertThat(reload(row).getAttempts()).isEqualTo(2);
        assertThat(reload(row).getProcessedAt()).isNotNull();
    }

    @Test
    void relayClaimKeepsCompletionCommittedAfterTheDueRowWasSelected() {
        EventPublication row = unsentRow(FIRST, "completion-overlap");
        clock.advance(Duration.ofSeconds(5));
        LocalDateTime completedAt = now();
        TransactionTemplate claim = new TransactionTemplate(transactionManager);
        TransactionTemplate completion = new TransactionTemplate(transactionManager);
        completion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);

        claim.executeWithoutResult(
                status -> {
                    EventPublication selected =
                            repository.findDue(now(), PageRequest.of(0, 1)).getFirst();
                    assertThat(selected.getId()).isEqualTo(row.getId());
                    assertThat(selected.isProcessed()).isFalse();

                    completion.executeWithoutResult(
                            inner ->
                                    repository
                                            .findById(row.getId())
                                            .orElseThrow()
                                            .markProcessed(completedAt));
                    selected.claim(now());
                });

        EventPublication after = reload(row);
        assertThat(after.getAttempts()).isEqualTo(2);
        assertThat(after.getProcessedAt()).isEqualTo(completedAt);
        clock.advance(Duration.ofSeconds(30));
        assertThat(repository.findDue(now(), PageRequest.of(0, 1))).isEmpty();
    }

    // T12: 등록되지 않은 핸들러의 줄은 실패한 시도처럼 다룬다. blue/green 배포 중 옛 서버의 릴레이가 새 핸들러의 줄을 집는 경우다
    @Test
    void rowOfUnknownHandlerIsDeferredLikeFailedAttempt(CapturedOutput output) {
        EventPublication row = unsentRow("test.unknown", "t12");
        clock.advance(Duration.ofSeconds(5));

        assertThat(relay.relay()).isZero();
        EventExecutorIdle.waitFor(eventExecutor);

        EventPublication after = reload(row);
        assertThat(after.getAttempts()).isEqualTo(2);
        assertThat(after.getNextAttemptAt()).isEqualTo(now().plusSeconds(30));
        assertThat(after.getProcessedAt()).isNull();
        assertThat(output.getOut())
                .contains("\"level\":\"WARN\"")
                .contains("handler=test.unknown, publicationId=" + row.getId() + ", attempts=2");
    }

    // T12: 등록되지 않은 핸들러의 줄도 다섯 번을 모두 쓰면 멈추고 오류 로그와 exhausted 지표를 남긴다
    @Test
    void rowOfUnknownHandlerStopsAfterFiveAttempts(CapturedOutput output) {
        EventPublication row = unsentRow("test.unknown", "t12-stop");
        double exhaustedBefore = exhaustedCount("test.unknown");
        List<Duration> gaps =
                List.of(
                        Duration.ofSeconds(5),
                        Duration.ofSeconds(30),
                        Duration.ofMinutes(5),
                        Duration.ofMinutes(30));
        // 2번째에서 5번째 시도: 핸들러를 찾지 못해 실패로 보고 미룬다
        for (int attempt = 2; attempt <= 5; attempt++) {
            clock.advance(gaps.get(attempt - 2));
            relayAndWait();
            EventPublication after = reload(row);
            assertThat(after.getAttempts()).isEqualTo(attempt);
            assertThat(after.getNextAttemptAt()).isNotNull();
        }
        assertThat(exhaustedCount("test.unknown")).isEqualTo(exhaustedBefore);

        // 다섯 번을 모두 썼으므로 다음 차례에 멈춘다
        clock.advance(Duration.ofMinutes(30));
        relayAndWait();

        EventPublication stopped = reload(row);
        assertThat(stopped.getNextAttemptAt()).isNull();
        assertThat(stopped.getProcessedAt()).isNull();
        assertThat(stopped.getAttempts()).isEqualTo(5);
        assertThat(exhaustedCount("test.unknown")).isEqualTo(exhaustedBefore + 1);
        assertThat(output.getOut())
                .contains("\"level\":\"ERROR\"")
                .contains("handler=test.unknown, publicationId=" + row.getId() + ", attempts=5");
    }

    // T13
    @Test
    void startupRunDeliversRemainingRowsRightAway() {
        EventPublication row = unsentRow(SECOND, "t13");
        clock.advance(Duration.ofSeconds(6));

        new EventPublicationRelayScheduler(relay).onStartup();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(reload(row).getProcessedAt()).isNotNull();
        assertThat(handlers.received(SECOND)).containsExactly(TestDurableEvent.of("t13"));
    }

    // T14
    @Test
    void relayScheduleRunsEveryThreeSecondsWithShortLocks() throws NoSuchMethodException {
        Method periodic = EventPublicationRelayScheduler.class.getMethod("everyThreeSeconds");
        assertThat(periodic.getAnnotation(Scheduled.class).cron()).isEqualTo("1/3 * * * * *");
        SchedulerLock lock = periodic.getAnnotation(SchedulerLock.class);
        assertThat(lock.name()).isEqualTo("eventPublicationRelay");
        // 기본 최소 잠금(30초)을 쓰면 3초 주기가 30초 주기가 된다(SchedulingConfig)
        assertThat(Duration.parse(lock.lockAtLeastFor())).isLessThan(Duration.ofSeconds(3));
        assertThat(Duration.parse(lock.lockAtMostFor())).isEqualTo(Duration.ofMinutes(1));

        Method startup = EventPublicationRelayScheduler.class.getMethod("onStartup");
        assertThat(startup.getAnnotation(EventListener.class).value())
                .containsExactly(ApplicationReadyEvent.class);
        SchedulerLock startupLock = startup.getAnnotation(SchedulerLock.class);
        assertThat(startupLock.name()).isEqualTo("eventPublicationRelay.startup");
        assertThat(Duration.parse(startupLock.lockAtLeastFor())).isLessThan(Duration.ofSeconds(3));
    }

    private double exhaustedCount(String handlerId) {
        Counter counter =
                meterRegistry
                        .find(EventPublicationDelivery.EXHAUSTED_METRIC)
                        .tag("handler", handlerId)
                        .counter();
        return counter == null ? 0 : counter.count();
    }

    // ADR-0039. Kafka를 켠 서버의 릴레이는 토픽 앞으로 쓴 줄을 건드리지 않는다
    @Test
    void 제외한_핸들러를_뺀_차례가_된_줄만_가져온다() {
        EventPublication dueNow = unsentRow(FIRST, "due");
        unsentRow(SECOND, "excluded");
        clock.set(dueNow.getNextAttemptAt().atZone(SEOUL).toInstant());

        assertThat(repository.findDueExcept(now(), List.of(SECOND), PageRequest.of(0, 10)))
                .extracting(EventPublication::getId)
                .containsExactly(dueNow.getId());
        assertThat(
                        repository.findDueExcept(
                                now().minusNanos(1_000), List.of(SECOND), PageRequest.of(0, 10)))
                .isEmpty();
    }

    // ADR-0039. JSON인 본문을 감싸면 다시 전달할 때 이벤트로 읽지 못한다
    @Test
    void 소비에_실패해_남긴_이벤트를_릴레이가_다시_전달한다() {
        TestDurableEvent event = TestDurableEvent.of("parked");
        delivery.park(registry.find(FIRST).orElseThrow(), delivery.write(event));
        clock.advance(Duration.ofSeconds(5));

        relayAndWait();

        assertThat(handlers.received(FIRST)).containsExactly(event);
    }

    @Test
    void JSON이_아닌_본문은_JSON_문자열로_감싸_남긴다() {
        delivery.park(registry.find(FIRST).orElseThrow(), "깨진 본문");

        assertThat(repository.findAll())
                .singleElement()
                .extracting(EventPublication::getPayload)
                .isEqualTo("\"깨진 본문\"");
    }

    @Test
    void 처리한_줄과_차례가_남은_줄은_멈춘_줄이_아니다() {
        EventPublication row = unsentRow(FIRST, "stopped");
        assertThat(row.isStopped()).isFalse();

        row.markProcessed(now());

        assertThat(row.isStopped()).isFalse();
    }
}
