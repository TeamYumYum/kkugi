package com.ssafy.kkugi.global.event;

import static com.ssafy.kkugi.global.event.DurableEventTestConfig.RecordingHandlers.FIRST;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.global.event.DurableEventTestConfig.MovableClock;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 S15P31E101-792 T16. 테스트 설정은 정리 작업의 정기 실행을 끄므로(cleanup-enabled: false) 정리를 직접 부른다.
@SpringBootTest
@Import(DurableEventTestConfig.class)
class EventPublicationCleanupTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant T0 = Instant.parse("2026-11-19T03:00:00Z");

    @Autowired private EventPublicationCleanup cleanup;
    @Autowired private EventPublicationRepository repository;
    @Autowired private EventPublicationDelivery delivery;
    @Autowired private MovableClock clock;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    @BeforeEach
    void setUp() {
        EventExecutorIdle.waitFor(eventExecutor);
        repository.deleteAllInBatch();
        clock.set(T0);
    }

    @AfterEach
    void tearDown() {
        repository.deleteAllInBatch();
        clock.reset();
    }

    private LocalDateTime at(Duration beforeT0) {
        return LocalDateTime.ofInstant(T0.minus(beforeT0), SEOUL);
    }

    private EventPublication row(String key, LocalDateTime createdAt) {
        return EventPublication.record(
                TestDurableEvent.class.getName(),
                FIRST,
                delivery.write(TestDurableEvent.of(key)),
                createdAt);
    }

    private EventPublication processedRow(String key, Duration processedBeforeT0) {
        EventPublication row = row(key, at(processedBeforeT0.plusMinutes(1)));
        row.markProcessed(at(processedBeforeT0));
        return repository.save(row);
    }

    // T16
    @Test
    void deletesOnlyRowsProcessedMoreThanSevenDaysAgo() {
        EventPublication processed8DaysAgo = processedRow("8d", Duration.ofDays(8));
        EventPublication processed1DayAgo = processedRow("1d", Duration.ofDays(1));
        EventPublication unprocessed = repository.save(row("pending", at(Duration.ofDays(8))));
        EventPublication stoppedRow = row("stopped", at(Duration.ofDays(8)));
        stoppedRow.stop();
        EventPublication stopped = repository.save(stoppedRow);

        int deleted = cleanup.cleanUp();

        assertThat(deleted).isEqualTo(1);
        assertThat(repository.findAll())
                .extracting(EventPublication::getId)
                .containsExactlyInAnyOrder(
                        processed1DayAgo.getId(), unprocessed.getId(), stopped.getId())
                .doesNotContain(processed8DaysAgo.getId());
    }

    // T16: 보관 기간의 경계. 처리한 지 정확히 7일인 줄은 아직 지우지 않는다
    @Test
    void keepsRowProcessedExactlySevenDaysAgo() {
        EventPublication boundary = processedRow("7d", Duration.ofDays(7));

        assertThat(cleanup.cleanUp()).isZero();
        assertThat(repository.findById(boundary.getId())).isPresent();
    }

    // T16: 1,000줄 묶음을 넘는 양도 묶음마다 커밋하며 모두 지운다
    @Test
    void deletesInBatchesOfThousandUntilNoneLeft() {
        List<EventPublication> rows = new ArrayList<>();
        for (int i = 0; i < EventPublicationCleanup.BATCH_SIZE + 1; i++) {
            EventPublication row = row("bulk-" + i, at(Duration.ofDays(9)));
            row.markProcessed(at(Duration.ofDays(8)));
            rows.add(row);
        }
        repository.saveAll(rows);
        EventPublication recent = processedRow("recent", Duration.ofDays(1));

        int deleted = cleanup.cleanUp();

        assertThat(deleted).isEqualTo(EventPublicationCleanup.BATCH_SIZE + 1);
        assertThat(repository.findAll())
                .extracting(EventPublication::getId)
                .containsExactly(recent.getId());
    }

    // T16
    @Test
    void cleanupRunsDailyAt0440SeoulUnderItsOwnLock() throws NoSuchMethodException {
        Method daily = EventPublicationCleanupScheduler.class.getMethod("daily");
        Scheduled scheduled = daily.getAnnotation(Scheduled.class);
        assertThat(scheduled.cron()).isEqualTo("0 40 4 * * *");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
        assertThat(daily.getAnnotation(SchedulerLock.class).name())
                .isEqualTo("eventPublicationCleanup");
    }
}
