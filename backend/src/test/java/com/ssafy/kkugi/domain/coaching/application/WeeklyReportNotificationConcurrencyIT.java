package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 월요일 9시 정기 알림과 관리자 수동 알림이 겹쳐도 도착 알림이 한 번만 가는지 MySQL 8.4에서 본다. 앞선 쪽이 보낸 시각을 적고 커밋하기 전에 뒤따르는 쪽을
 * 시작한다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class WeeklyReportNotificationConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 95_301L;
    private static final LocalDate LAST_WEEK =
            LocalDate.now(ZoneId.of("Asia/Seoul"))
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    .minusWeeks(1);

    @Autowired private WeeklyReportNotificationService service;
    @Autowired private WeeklyReportRepository reports;
    @MockitoBean private WeeklyReportNotifier notifier;

    private final AtomicInteger sent = new AtomicInteger();
    private final CountDownLatch firstSending = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void setUp() {
        reports.saveAndFlush(WeeklyReportPersistenceTest.report(A, LAST_WEEK));
    }

    @AfterEach
    void cleanUp() {
        reports.deleteAll();
    }

    @Test
    void 혼자_차례로_실행하면_알림은_한_번이다() {
        countSends(false);

        service.notifyLastWeek();
        service.notifyNow(A, LAST_WEEK);

        assertThat(sent).hasValue(1);
    }

    @RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")
    void 겹쳐_수동_알림이_정기_알림_중에_와도_한_번만_보낸다() throws Exception {
        assertSentOnce(service::notifyLastWeek, () -> service.notifyNow(A, LAST_WEEK));
    }

    @RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")
    void 겹쳐_정기_알림이_수동_알림_중에_와도_한_번만_보낸다() throws Exception {
        assertSentOnce(() -> service.notifyNow(A, LAST_WEEK), service::notifyLastWeek);
    }

    private void assertSentOnce(Runnable first, Runnable second) throws Exception {
        countSends(true);

        CompletableFuture<Void> leading = CompletableFuture.runAsync(first);
        assertThat(firstSending.await(10, TimeUnit.SECONDS)).isTrue();
        CompletableFuture<Void> following = CompletableFuture.runAsync(second);
        try {
            // 잠금이 있으면 뒤따르는 쪽은 여기서 끝나지 못한다. 없으면 이 사이에 끝까지 간다
            following.get(1, TimeUnit.SECONDS);
        } catch (TimeoutException waiting) {
            // 앞선 쪽의 커밋을 기다리는 정상 상태다
        } finally {
            release.countDown();
        }
        leading.get(10, TimeUnit.SECONDS);
        following.get(10, TimeUnit.SECONDS);

        assertThat(sent).hasValue(1);
    }

    /** 첫 발송을 붙잡아 앞선 트랜잭션이 커밋하지 못하게 한다. */
    private void countSends(boolean holdFirst) {
        doAnswer(
                        invocation -> {
                            if (sent.incrementAndGet() == 1 && holdFirst) {
                                firstSending.countDown();
                                release.await(10, TimeUnit.SECONDS);
                            }
                            return null;
                        })
                .when(notifier)
                .notifyArrival(anyLong(), any());
    }
}
