package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgeWriter;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.workout.application.WeeklyWorkoutActivity;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.EventRetry;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-815 T4~T10, T13, T14. 주간 운동 판정이 발행 기록을 거쳐 운동 스트릭과 마일스톤 뱃지에 닿는 경로를 운영과 같은 MySQL
 * 8.4에서 본다. 스키마와 뱃지 정의는 Flyway가 실제 마이그레이션으로 만든다.
 *
 * <p>테스트 설정은 릴레이의 정기 실행을 끄므로 릴레이를 직접 부른다. 다시 전달할 시각은 기록의 {@code next_attempt_at}을 과거로 옮겨 앞당긴다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다. Docker가 없으면 건너뛰지 않고 실패한다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class WeeklyWorkoutStreakDurableMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final String HANDLER = "growth.streak-on-weekly-workout-goal-judged";
    private static final long MEMBER = 815_001L;

    /** 2026-10-19는 월요일이다. */
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 19);

    private static final LocalDateTime JUDGED_AT = LocalDateTime.of(2026, 10, 21, 9, 0);
    private static final WeeklyWorkoutGoalJudged ACHIEVED =
            new WeeklyWorkoutGoalJudged(MEMBER, WEEK, true);

    /** 판정 Writer의 트랜잭션 안, 커밋 직전에 끼어드는 지점(T4) */
    static class BeforeCommit {
        volatile Runnable action = () -> {};

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        public void on(WeeklyWorkoutGoalJudged event) {
            action.run();
        }
    }

    @TestConfiguration
    static class Hooks {
        @Bean
        BeforeCommit beforeCommit() {
            return new BeforeCommit();
        }
    }

    @Autowired private BeforeCommit beforeCommit;
    @Autowired private WeeklyWorkoutJudgeWriter writer;
    @Autowired private WeeklyWorkoutJudgmentService judgmentService;
    @Autowired private WeeklyWorkoutGoalRepository goals;
    @Autowired private WeeklyWorkoutGoalJudgedHandler handler;
    @Autowired private GrowthService growthService;
    @Autowired private GrowthRecordRepository growthRecords;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;
    @MockitoBean private WorkoutRecordQueryService workouts;
    // 실제 구현을 돌려 알림함에 남는 것까지 본다. 발송은 테스트 설정에서 꺼져 있다
    @MockitoSpyBean private BadgeNotifier badgeNotifier;
    @MockitoSpyBean private GrowthRecorder recorder;
    @MockitoSpyBean private EventRetry retry;

    @BeforeEach
    void setUp() {
        clean();
        // 알림함은 회원 행이 있어야 남는다
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEMBER);
        growthService.start(MEMBER, WEEK.minusWeeks(3));
    }

    @AfterEach
    void clean() {
        beforeCommit.action = () -> {};
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 두 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
        for (String table :
                List.of(
                        "member_notification",
                        "member_badge",
                        "growth_weekly_judgment",
                        "growth_record",
                        "growth_member_lock",
                        "weekly_workout_judgment",
                        "weekly_workout_goal")) {
            jdbc.update("delete from " + table + " where member_id = ?", MEMBER);
        }
        jdbc.update("delete from member where id = ?", MEMBER);
    }

    // T4. Writer가 REQUIRES_NEW라 바깥 롤백으로는 되돌릴 수 없으므로 커밋 직전에 안에서 실패하게 한다
    @Test
    void 판정_커밋과_발행_기록이_함께_남는다() {
        AtomicInteger judgedInside = new AtomicInteger();
        AtomicInteger publishedInside = new AtomicInteger();
        beforeCommit.action =
                () -> {
                    judgedInside.set(coachingJudgments());
                    publishedInside.set(publications(WEEK).size());
                    throw new IllegalStateException("테스트가 일부러 낸 커밋 전 실패");
                };
        assertThatThrownBy(() -> judge(WEEK, true)).isInstanceOf(IllegalStateException.class);
        EventExecutorIdle.waitFor(eventExecutor);

        // 실패한 시점에는 둘 다 쓰여 있었고, 롤백되어 둘 다 사라졌다
        assertThat(judgedInside).hasValue(1);
        assertThat(publishedInside).hasValue(1);
        assertThat(coachingJudgments()).isZero();
        assertThat(publications(WEEK)).isEmpty();
        verify(recorder, never()).applyWeekly(any(), any(), anyBoolean());

        // 커밋 전에는 다른 연결에서 둘 다 보이지 않고, 커밋하면 둘 다 보인다
        AtomicInteger visibleOutside = new AtomicInteger(-1);
        beforeCommit.action =
                () ->
                        CompletableFuture.runAsync(
                                        () ->
                                                visibleOutside.set(
                                                        coachingJudgments()
                                                                + publications(WEEK).size()))
                                .join();
        judge(WEEK, true);
        assertThat(visibleOutside).hasValue(0);
        assertThat(coachingJudgments()).isEqualTo(1);
        assertThat(publications(WEEK)).hasSize(1);

        // MySQL JSON 칸의 본문이 되읽혀 스트릭까지 반영된다
        EventExecutorIdle.waitFor(eventExecutor);
        assertProcessed(1);
        assertReflectedOnce();
    }

    // T5
    @Test
    void 즉시_전달이_빠져도_릴레이가_운동_스트릭을_반영한다() throws Exception {
        loseImmediateDelivery(() -> judge(WEEK, true), 1);

        // 판정은 커밋되었지만 전달은 사라졌다
        assertThat(coachingJudgments()).isEqualTo(1);
        assertThat(publication().processedAt()).isNull();
        assertThat(growthJudgments()).isZero();
        assertThat(workoutStreak()).isZero();

        makeDue(WEEK);
        relay();

        assertReflectedOnce();
        assertProcessed(2);
    }

    // T6. 반영을 커밋한 뒤 처리됨 표시 전에 서버가 꺼지면 같은 기록이 다시 온다
    @Test
    void 같은_이벤트가_두_번_와도_한_번만_반영된다() {
        judge(WEEK, true);
        EventExecutorIdle.waitFor(eventExecutor);
        assertReflectedOnce();

        loseProcessedMark();
        relay();

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertReflectedOnce();
        assertProcessed(2);
    }

    // T6. 커밋 직후 전달이 5초를 넘겨 릴레이의 전달과 겹친 상황이다
    @Test
    void 같은_이벤트의_두_전달이_동시에_돌아도_한_번만_반영된다() {
        deliverTwiceAtOnce();

        assertReflectedOnce();
        assertProcessed(2);
    }

    // T7. 쓰기까지 마친 뒤 트랜잭션 안에서 실패하게 해, 실패한 시도의 쓰기가 남지 않는 것도 본다
    @Test
    void 반영이_실패하면_다시_전달된다() {
        failFirstReflectionAfterWrite();

        judge(WEEK, true);
        EventExecutorIdle.waitFor(eventExecutor);

        verify(recorder, times(1)).applyWeekly(MEMBER, WEEK, true);
        assertThat(growthJudgments()).isZero();
        assertThat(workoutStreak()).isZero();
        Publication failed = publication();
        assertThat(failed.processedAt()).isNull();
        assertThat(failed.attempts()).isEqualTo(1);
        assertThat(failed.nextAttemptAt()).isEqualTo(failed.createdAt().plusSeconds(5));

        makeDue(WEEK);
        relay();

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertReflectedOnce();
        assertProcessed(2);
    }

    // T8, D6. 즉시 판정은 이벤트 스레드에서 돈다. 그 스레드가 판정을 커밋할 때 대기열이 차 있으면 전달도 그 스레드가 커밋 뒤 콜백 안에서 바로 돌린다.
    // 종료 중의 호출자 실행도 같은 경로다(AsyncEventConfig.WarnAndCallerRuns)
    @Test
    void 이벤트_스레드가_전달을_직접_돌려도_한_번만_반영된다() throws Exception {
        judgeWithDeliveryInCommitCallback();

        // U1. Growth 반영은 새 트랜잭션에서 커밋되었다. 처리됨 표시는 끝난 트랜잭션에 참여해 남지 않았다
        assertThat(coachingJudgments()).isEqualTo(1);
        assertReflectedOnce();
        assertThat(publication().processedAt()).isNull();
        assertThat(publication().attempts()).isEqualTo(1);

        makeDue(WEEK);
        relay();

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertReflectedOnce();
        assertProcessed(2);
        // 첫 주 달성 뱃지와 알림도 한 번이다
        assertMilestoneOnce(1);
    }

    // T14. T8의 경로에서 반영이 실패해도 판정을 깨지 않고, 실패한 시도의 쓰기도 남지 않는다
    @Test
    void 콜백_안의_전달이_실패해도_판정은_끝나고_다시_전달된다() throws Exception {
        failFirstReflectionAfterWrite();

        judgeWithDeliveryInCommitCallback();

        verify(recorder, times(1)).applyWeekly(MEMBER, WEEK, true);
        assertThat(coachingJudgments()).isEqualTo(1);
        assertThat(growthJudgments()).isZero();
        assertThat(workoutStreak()).isZero();
        assertThat(memberBadges()).isEmpty();
        // 포트는 지급 트랜잭션 안에서 불리고 구현이 커밋 뒤에만 남긴다. 그래서 호출은 있었지만 롤백되어 알림함에는 없다
        verify(badgeNotifier, times(1)).notifyAwarded(eq(MEMBER), eq(workoutBadge(1)), anyString());
        assertThat(inboxKeys()).isEmpty();
        assertThat(publication().processedAt()).isNull();
        assertThat(publication().attempts()).isEqualTo(1);

        makeDue(WEEK);
        relay();

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertThat(coachingJudgments()).isEqualTo(1);
        assertReflectedOnce();
        assertBadgesAndInbox(1);
        // 실패한 첫 시도와 성공한 두 번째 시도가 한 번씩 불렀고, 남은 알림은 하나다
        verify(badgeNotifier, times(2)).notifyAwarded(eq(MEMBER), eq(workoutBadge(1)), anyString());
        verifyNoMoreInteractions(badgeNotifier);
        assertProcessed(2);
    }

    // T9
    @Test
    void 문의_복구_뒤에_늦게_온_미달성은_복구를_덮지_않는다() throws Exception {
        loseImmediateDelivery(() -> judge(WEEK, false), 1);
        growthService.recoverWeeklyResult(MEMBER, WEEK);
        assertReflectedOnce();

        makeDue(WEEK);
        relay();

        verify(recorder).applyWeekly(MEMBER, WEEK, false);
        assertReflectedOnce();
        assertProcessed(2);
    }

    // T10
    @Test
    void 주가_뒤바뀌어_와도_스트릭이_같다() throws Exception {
        LocalDate nextWeek = WEEK.plusWeeks(1);
        loseImmediateDelivery(
                () -> {
                    judge(WEEK, true);
                    judge(nextWeek, true);
                },
                2);

        makeDue(nextWeek);
        relay();
        assertThat(growthWeeks()).containsExactly(nextWeek);

        makeDue(WEEK);
        relay();

        assertThat(growthWeeks()).containsExactly(WEEK, nextWeek);
        assertThat(workoutStreak()).isEqualTo(2);
        assertThat(publications(WEEK)).singleElement().matches(p -> p.processedAt() != null);
        assertThat(publications(nextWeek)).singleElement().matches(p -> p.processedAt() != null);
    }

    // T13. 차례로 두 번
    @Test
    void 중복_전달에도_마일스톤_뱃지와_알림은_한_번이다_차례로() {
        threeWeeksAchieved();
        judge(WEEK, true);
        EventExecutorIdle.waitFor(eventExecutor);
        assertFourWeekMilestoneOnce();

        handler.on(ACHIEVED);

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertFourWeekMilestoneOnce();
        assertProcessed(1);
    }

    // T13. 동시에 두 번
    @Test
    void 중복_전달에도_마일스톤_뱃지와_알림은_한_번이다_동시에() {
        threeWeeksAchieved();

        deliverTwiceAtOnce();

        assertFourWeekMilestoneOnce();
        assertProcessed(2);
    }

    // T13. 처리됨 표시가 빠진 뒤 다시
    @Test
    void 중복_전달에도_마일스톤_뱃지와_알림은_한_번이다_표시가_빠진_뒤() {
        threeWeeksAchieved();
        judge(WEEK, true);
        EventExecutorIdle.waitFor(eventExecutor);
        assertFourWeekMilestoneOnce();

        loseProcessedMark();
        relay();

        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        assertFourWeekMilestoneOnce();
        assertProcessed(2);
    }

    /** 운동 4주 마일스톤 바로 앞까지 채운다. 다음 한 주의 달성이 4주 뱃지를 준다(BadgeStreakKind.WORKOUT) */
    private void threeWeeksAchieved() {
        for (int back = 3; back >= 1; back--) {
            growthService.applyWeeklyResult(MEMBER, WEEK.minusWeeks(back), true);
        }
        assertThat(workoutStreak()).isEqualTo(3);
        assertThat(memberBadges()).containsExactly(workoutBadge(1));
        clearInvocations(badgeNotifier, recorder);
    }

    private void judge(LocalDate week, boolean achieved) {
        writer.write(
                WeeklyWorkoutJudgment.of(
                        MEMBER, week, achieved ? 1 : 0, 1, week.plusDays(2).atTime(9, 0)));
    }

    /** 첫 반영은 쓰기까지 마친 뒤 트랜잭션 안에서 실패하고, 다음부터는 정상이다(T7, T14) */
    private void failFirstReflectionAfterWrite() {
        doAnswer(
                        invocation -> {
                            invocation.callRealMethod();
                            throw new IllegalStateException("테스트가 일부러 낸 반영 실패");
                        })
                .doCallRealMethod()
                .when(recorder)
                .applyWeekly(eq(MEMBER), any(), anyBoolean());
    }

    /** 커밋 직후 전달과 릴레이의 전달이 모두 반영에 들어선 뒤에야 풀어 준다. 한쪽만 들어오면 장벽이 시간 초과로 깨져 테스트가 실패한다 */
    private void deliverTwiceAtOnce() {
        CyclicBarrier bothInside = new CyclicBarrier(2);
        AtomicInteger finished = new AtomicInteger();
        doAnswer(
                        invocation -> {
                            bothInside.await(10, TimeUnit.SECONDS);
                            Object result = invocation.callRealMethod();
                            finished.incrementAndGet();
                            return result;
                        })
                .when(recorder)
                .applyWeekly(eq(MEMBER), any(), anyBoolean());

        judge(WEEK, true);
        await().atMost(Duration.ofSeconds(5)).until(() -> bothInside.getNumberWaiting() == 1);
        makeDue(WEEK);
        relay();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(bothInside.isBroken()).isFalse();
        verify(recorder, times(2)).applyWeekly(MEMBER, WEEK, true);
        // 두 전달 모두 예외 없이 끝났다
        assertThat(finished).hasValue(2);
    }

    /**
     * 서버가 커밋 직후 꺼진 상황을 만든다. 이벤트 작업자를 모두 붙잡아 두고 작업을 돌려 즉시 전달이 메모리 대기열에만 있게 한 뒤, 대기열을 비운다. 서버가 꺼지면
     * 대기열이 사라지는 것과 같다.
     */
    private void loseImmediateDelivery(Runnable commit, int deliveries)
            throws InterruptedException {
        EventExecutorIdle.waitFor(eventExecutor);
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int worker = 0; worker < pool.getCorePoolSize(); worker++) {
                eventExecutor.execute(
                        () -> {
                            occupied.countDown();
                            awaitQuietly(release);
                        });
            }
            assertThat(occupied.await(10, TimeUnit.SECONDS)).isTrue();
            commit.run();
            // 사라질 전달이 실제로 대기열에 있었다
            assertThat(pool.getQueue()).hasSize(deliveries);
            pool.getQueue().clear();
        } finally {
            release.countDown();
        }
        EventExecutorIdle.waitFor(eventExecutor);
    }

    /** 즉시 판정을 이벤트 스레드에서 돌려 전달이 그 스레드의 커밋 뒤 콜백 안에서 돌게 하고, 실제로 그렇게 돌았는지 확인한다(T8, T14) */
    private void judgeWithDeliveryInCommitCallback() throws Exception {
        goals.save(WeeklyWorkoutGoal.firstWeek(MEMBER, WEEK));
        given(workouts.weeklyActivities(MEMBER, WEEK))
                .willReturn(List.of(new WeeklyWorkoutActivity(1L, JUDGED_AT, JUDGED_AT, 3, 3)));
        List<Delivery> deliveries = new CopyOnWriteArrayList<>();
        // 핸들러가 가장 먼저 부르는 곳이다. 여기서는 Growth가 바깥 트랜잭션을 멈추기 전이라 전달이 놓인 자리를 그대로 볼 수 있다
        doAnswer(
                        invocation -> {
                            deliveries.add(Delivery.here());
                            return invocation.callRealMethod();
                        })
                .when(retry)
                .run(anyString(), any());

        Judging judging =
                runOnEventThreadWithFullQueue(
                        () -> judgmentService.judgeAfterWorkout(MEMBER, JUDGED_AT));

        // 판정 호출이 예외 없이 끝났고, 전달은 판정을 커밋한 그 이벤트 스레드의 커밋 뒤 콜백에서 돌았다
        assertThat(judging.error()).isNull();
        assertThat(judging.thread().getName())
                .startsWith(AsyncEventConfig.THREAD_NAME_PREFIX)
                .doesNotStartWith(AsyncEventConfig.RECOVERY_THREAD_NAME_PREFIX);
        assertThat(deliveries)
                .containsExactly(new Delivery(judging.thread(), true, true, true, true));
    }

    /** 이벤트 스레드 하나를 작업이 차지하고 나머지를 붙잡아 둔 채 대기열을 끝까지 채운 뒤, 그 이벤트 스레드에서 작업을 돌린다 */
    private Judging runOnEventThreadWithFullQueue(Runnable task) throws Exception {
        EventExecutorIdle.waitFor(eventExecutor);
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch full = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Judging> result = new CompletableFuture<>();
        try {
            eventExecutor.execute(
                    () -> {
                        occupied.countDown();
                        awaitQuietly(full);
                        Throwable error = null;
                        try {
                            task.run();
                        } catch (Throwable e) {
                            error = e;
                        }
                        result.complete(new Judging(Thread.currentThread(), error));
                    });
            for (int worker = 1; worker < pool.getCorePoolSize(); worker++) {
                eventExecutor.execute(
                        () -> {
                            occupied.countDown();
                            awaitQuietly(release);
                        });
            }
            assertThat(occupied.await(10, TimeUnit.SECONDS)).isTrue();
            while (pool.getQueue().remainingCapacity() > 0) {
                eventExecutor.execute(() -> {});
            }
            assertThat(pool.getQueue()).isNotEmpty();
            full.countDown();
            return result.get(30, TimeUnit.SECONDS);
        } finally {
            full.countDown();
            release.countDown();
            EventExecutorIdle.waitFor(eventExecutor);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** 다음 시도 시각이 지난 것으로 만든다 */
    private void makeDue(LocalDate week) {
        assertThat(
                        jdbc.update(
                                "update event_publication set next_attempt_at = ?"
                                        + " where handler_id = ? and processed_at is null"
                                        + " and json_unquote(json_extract(payload,"
                                        + " '$.weekStartDate')) = ?",
                                LocalDateTime.of(2026, 1, 1, 0, 0),
                                HANDLER,
                                week.toString()))
                .isEqualTo(1);
    }

    /** 반영은 커밋되었는데 처리됨 표시가 남지 않은 상태로 되돌리고, 다시 전달할 차례로 만든다 */
    private void loseProcessedMark() {
        assertThat(
                        jdbc.update(
                                "update event_publication set processed_at = null"
                                        + " where handler_id = ? and processed_at is not null",
                                HANDLER))
                .isEqualTo(1);
        makeDue(WEEK);
    }

    /** 릴레이 한 회차를 돌리고 넘긴 전달이 끝날 때까지 기다린다. 릴레이는 global.event 밖에서 보이지 않으므로 빈 이름으로 부른다 */
    private void relay() {
        Integer submitted =
                ReflectionTestUtils.invokeMethod(context.getBean("eventPublicationRelay"), "relay");
        assertThat(submitted).isEqualTo(1);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
    }

    private void assertReflectedOnce() {
        assertThat(
                        jdbc.queryForList(
                                "select is_achieved from growth_weekly_judgment"
                                        + " where member_id = ?",
                                Boolean.class,
                                MEMBER))
                .containsExactly(true);
        assertThat(growthWeeks()).containsExactly(WEEK);
        assertThat(workoutStreak()).isEqualTo(1);
    }

    /** 4주 뱃지는 이번 주의 반영으로 한 번만 지급되고 한 번만 알린다 */
    private void assertFourWeekMilestoneOnce() {
        assertThat(growthWeeks())
                .containsExactly(WEEK.minusWeeks(3), WEEK.minusWeeks(2), WEEK.minusWeeks(1), WEEK);
        assertThat(workoutStreak()).isEqualTo(4);
        assertMilestoneOnce(1, 4);
    }

    /** 받은 뱃지가 이 문턱들뿐이고, 마지막 문턱의 알림만 한 번 나갔다 */
    private void assertMilestoneOnce(int... thresholds) {
        assertBadgesAndInbox(thresholds);
        verify(badgeNotifier, times(1))
                .notifyAwarded(
                        eq(MEMBER),
                        eq(workoutBadge(thresholds[thresholds.length - 1])),
                        anyString());
        verifyNoMoreInteractions(badgeNotifier);
    }

    /** 뱃지와 알림함이 마일스톤마다 하나씩이다 */
    private void assertBadgesAndInbox(int... thresholds) {
        List<Long> badges = Arrays.stream(thresholds).mapToObj(this::workoutBadge).toList();
        assertThat(memberBadges()).containsExactlyInAnyOrderElementsOf(badges);
        assertThat(inboxKeys())
                .containsExactlyInAnyOrderElementsOf(
                        badges.stream().map(FirstRecordBadgeAwarded::notificationKey).toList());
    }

    private List<String> inboxKeys() {
        return jdbc.queryForList(
                "select notification_key from member_notification where member_id = ?",
                String.class,
                MEMBER);
    }

    private long workoutBadge(int threshold) {
        return jdbc.queryForObject(
                "select id from badge where category = 'WORKOUT'"
                        + " and condition_kind = 'STREAK_WEEKS' and threshold = ?",
                Long.class,
                threshold);
    }

    private List<Long> memberBadges() {
        return jdbc.queryForList(
                "select badge_id from member_badge where member_id = ?", Long.class, MEMBER);
    }

    private int coachingJudgments() {
        return jdbc.queryForObject(
                "select count(*) from weekly_workout_judgment where member_id = ?",
                Integer.class,
                MEMBER);
    }

    private int growthJudgments() {
        return growthWeeks().size();
    }

    private List<LocalDate> growthWeeks() {
        return jdbc.queryForList(
                "select week_start_date from growth_weekly_judgment where member_id = ?"
                        + " order by week_start_date",
                LocalDate.class,
                MEMBER);
    }

    private int workoutStreak() {
        return growthRecords.findByMemberId(MEMBER).orElseThrow().getWorkoutStreak().getCurrent();
    }

    private void assertProcessed(int attempts) {
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(attempts);
    }

    private Publication publication() {
        List<Publication> rows = publications(WEEK);
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private List<Publication> publications(LocalDate week) {
        return jdbc.query(
                "select attempts, next_attempt_at, processed_at, created_at from event_publication"
                        + " where handler_id = ? and json_extract(payload, '$.memberId') = ?"
                        + " and json_unquote(json_extract(payload, '$.weekStartDate')) = ?",
                (rs, n) ->
                        new Publication(
                                rs.getInt("attempts"),
                                rs.getObject("next_attempt_at", LocalDateTime.class),
                                rs.getObject("processed_at", LocalDateTime.class),
                                rs.getObject("created_at", LocalDateTime.class)),
                HANDLER,
                MEMBER,
                week.toString());
    }

    /** 발행 기록 한 줄에서 테스트가 보는 값이다 */
    private record Publication(
            int attempts,
            LocalDateTime nextAttemptAt,
            LocalDateTime processedAt,
            LocalDateTime createdAt) {}

    /** 이벤트 스레드에서 돌린 판정이 어느 스레드에서 어떻게 끝났는가 */
    private record Judging(Thread thread, Throwable error) {}

    /** 핸들러가 어느 스레드에서, 커밋 뒤 콜백 안에서 호출자 실행으로 돌았는가 */
    private record Delivery(
            Thread thread,
            boolean synchronizationActive,
            boolean transactionActive,
            boolean inAfterCommit,
            boolean inCallerRuns) {

        static Delivery here() {
            return new Delivery(
                    Thread.currentThread(),
                    TransactionSynchronizationManager.isSynchronizationActive(),
                    TransactionSynchronizationManager.isActualTransactionActive(),
                    calledFrom("TransactionSynchronizationUtils", "invokeAfterCommit"),
                    calledFrom("AsyncEventConfig$WarnAndCallerRuns", "rejectedExecution"));
        }

        private static boolean calledFrom(String type, String method) {
            return Arrays.stream(Thread.currentThread().getStackTrace())
                    .anyMatch(
                            frame ->
                                    frame.getClassName().endsWith("." + type)
                                            && frame.getMethodName().equals(method));
        }
    }
}
