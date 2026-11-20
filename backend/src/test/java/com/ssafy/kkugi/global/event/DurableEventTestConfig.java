package com.ssafy.kkugi.global.event;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 발행 기록 장치를 검사하는 테스트용 핸들러를 등록한다(플랜 3장). 운영 코드에는 테스트용 클래스를 두지 않으므로 테스트 소스에만 둔다.
 *
 * <p>{@code @TestConfiguration}이라 컴포넌트 검색에 잡히지 않는다. 그래서 이 설정을 가져오는 테스트의 컨텍스트에만 핸들러가 있다.
 *
 * <p>발행 기록의 시계를 테스트가 움직일 수 있는 시계로 바꾼다. 시각을 정하지 않으면 실제 시각을 쓰므로, 시계를 쓰지 않는 테스트에는 영향이 없다.
 */
@TestConfiguration
class DurableEventTestConfig {

    @Bean
    MovableClock movableClock() {
        return new MovableClock();
    }

    @Bean
    @Primary
    EventPublicationTime movableEventPublicationTime(MovableClock clock) {
        return new EventPublicationTime(clock);
    }

    @Bean
    RecordingHandlers recordingHandlers() {
        return new RecordingHandlers();
    }

    @Bean
    PlainAfterCommitListener plainAfterCommitListener() {
        return new PlainAfterCommitListener();
    }

    /** 받은 이벤트와 실행 스레드를 남긴다. 핸들러별로 실패하도록 바꿀 수 있다. */
    static class RecordingHandlers {

        static final String FIRST = "test.first";
        static final String SECOND = "test.second";

        final Map<String, List<TestDurableEvent>> received = new ConcurrentHashMap<>();
        final Map<String, List<String>> threads = new ConcurrentHashMap<>();
        final Map<String, Boolean> failing = new ConcurrentHashMap<>();
        final Map<String, Boolean> erroring = new ConcurrentHashMap<>();

        @DurableEventHandler(id = FIRST)
        public void first(TestDurableEvent event) {
            handle(FIRST, event);
        }

        @DurableEventHandler(id = SECOND)
        public void second(TestDurableEvent event) {
            handle(SECOND, event);
        }

        private void handle(String id, TestDurableEvent event) {
            received.computeIfAbsent(id, key -> new CopyOnWriteArrayList<>()).add(event);
            threads.computeIfAbsent(id, key -> new CopyOnWriteArrayList<>())
                    .add(Thread.currentThread().getName());
            if (failing.getOrDefault(id, false)) {
                throw new IllegalStateException("테스트가 일부러 낸 실패. handler=" + id);
            }
            if (erroring.getOrDefault(id, false)) {
                throw new AssertionError("테스트가 일부러 낸 Error. handler=" + id);
            }
        }

        List<TestDurableEvent> received(String id) {
            return received.getOrDefault(id, List.of());
        }

        List<String> threads(String id) {
            return threads.getOrDefault(id, List.of());
        }

        void reset() {
            received.clear();
            threads.clear();
            failing.clear();
            erroring.clear();
        }
    }

    /** 같은 이벤트를 듣는 기존 방식의 일반 핸들러다(플랜 T2, T4). */
    static class PlainAfterCommitListener {

        final AtomicInteger calls = new AtomicInteger();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        public void on(TestDurableEvent event) {
            calls.incrementAndGet();
        }
    }

    /** 테스트가 정한 시각에 멈춰 있는 시계. 정하지 않았으면 실제 시각이다. {@code withZone}으로 만든 시계도 같은 시각을 본다. */
    static class MovableClock extends Clock {

        private final AtomicReference<Instant> fixed;
        private final ZoneId zone;

        MovableClock() {
            this(new AtomicReference<>(), ZoneId.of("Asia/Seoul"));
        }

        private MovableClock(AtomicReference<Instant> fixed, ZoneId zone) {
            this.fixed = fixed;
            this.zone = zone;
        }

        void set(Instant instant) {
            fixed.set(instant);
        }

        void advance(Duration duration) {
            fixed.updateAndGet(instant -> instant.plus(duration));
        }

        void reset() {
            fixed.set(null);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new MovableClock(fixed, zone);
        }

        @Override
        public Instant instant() {
            Instant instant = fixed.get();
            return instant == null ? Instant.now() : instant;
        }
    }
}
