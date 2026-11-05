package com.ssafy.kkugi.global.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.DailyGoalJudgmentScheduler;
import com.ssafy.kkugi.domain.coaching.application.DailyGoalJudgmentService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotificationService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportService;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportStartup;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentScheduler;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-509 T1~T6. 두 스레드가 두 인스턴스 역할을 한다. 잠금은 같은 shedlock 테이블을 보므로 서버 두 대와 같은 경쟁이다.
// 최소 잠금은 운영값(30초)으로 둔다.
@SpringBootTest(properties = "kkugi.scheduler-lock.lock-at-least-for=PT30S")
class SchedulerLockTest {

    @Autowired private DailyGoalJudgmentScheduler dailyGoal;
    @Autowired private WeeklyWorkoutJudgmentScheduler weeklyWorkout;
    @Autowired private WeeklyReportStartup weeklyReportStartup;
    @Autowired private JdbcTemplate jdbc;

    @MockitoBean private DailyGoalJudgmentService dailyGoalService;
    @MockitoBean private WeeklyWorkoutJudgmentService weeklyWorkoutService;
    @MockitoBean private WeeklyReportService weeklyReportService;
    @MockitoBean private WeeklyReportNotificationService notificationService;

    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @BeforeEach
    void setUp() {
        // 컨텍스트 시작 때 돈 시작 작업의 잠금을 풀고 호출 기록을 지운다.
        // 행을 지우면 안 된다. ShedLock은 본 적 있는 잠금 이름을 기억해 UPDATE만 시도하므로, 행이 없으면 계속 잠긴 것으로 본다
        unlockAll();
        clearInvocations(
                dailyGoalService, weeklyWorkoutService, weeklyReportService, notificationService);
    }

    @AfterEach
    void tearDown() {
        release.countDown();
        unlockAll();
    }

    // T1
    @Test
    void concurrentStart_runsOnce() throws Exception {
        blockDailyGoal();
        CompletableFuture<Void> first = CompletableFuture.runAsync(dailyGoal::atMidnight);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        dailyGoal.atMidnight();
        release.countDown();
        first.get(5, TimeUnit.SECONDS);

        verify(dailyGoalService, times(1)).judgeUnjudgedDays();
    }

    // T2
    @Test
    void sameTickAfterFinish_skipped() {
        dailyGoal.atMidnight();
        dailyGoal.atMidnight();

        verify(dailyGoalService, times(1)).judgeUnjudgedDays();
    }

    // T3 (리뷰 U1로 기대값 변경). 시작 실행끼리는 서로 막고, 시작 실행의 최소 잠금이 정기 실행을 막지는 않는다
    @Test
    void startupAndCron_separateLocks() {
        dailyGoal.onStartup();
        dailyGoal.onStartup();
        dailyGoal.atMidnight();

        verify(dailyGoalService, times(2)).judgeUnjudgedDays();
    }

    // T4
    @Test
    void differentJobs_independent() throws Exception {
        blockDailyGoal();
        CompletableFuture<Void> first = CompletableFuture.runAsync(dailyGoal::atMidnight);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        weeklyWorkout.atWeekClose();
        release.countDown();
        first.get(5, TimeUnit.SECONDS);

        verify(weeklyWorkoutService, times(1)).closeUnjudgedWeeks();
    }

    // T5
    @Test
    void expiredLock_runsAgain() {
        dailyGoal.atMidnight();
        unlockAll();

        dailyGoal.atMidnight();

        verify(dailyGoalService, times(2)).judgeUnjudgedDays();
    }

    // T6
    @Test
    void weeklyReportStartup_runsOnce() throws Exception {
        blockDailyGoal();
        CompletableFuture<Void> first = CompletableFuture.runAsync(weeklyReportStartup::onStartup);
        assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();

        weeklyReportStartup.onStartup();
        release.countDown();
        first.get(5, TimeUnit.SECONDS);

        verify(dailyGoalService, times(1)).judgeUnjudgedDays();
        verify(weeklyWorkoutService, times(1)).closeUnjudgedWeeks();
        verify(weeklyReportService, atMost(1)).createLastWeek();
        verify(notificationService, atMost(1)).notifyLastWeek();
    }

    private void unlockAll() {
        jdbc.update("update shedlock set lock_until = ?", Timestamp.from(Instant.EPOCH));
    }

    private void blockDailyGoal() {
        willAnswer(
                        invocation -> {
                            entered.countDown();
                            assertThat(release.await(5, TimeUnit.SECONDS)).isTrue();
                            return null;
                        })
                .given(dailyGoalService)
                .judgeUnjudgedDays();
    }
}
