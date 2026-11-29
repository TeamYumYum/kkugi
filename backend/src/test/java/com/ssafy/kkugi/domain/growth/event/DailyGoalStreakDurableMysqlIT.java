package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.DailyGoalJudgeWriter;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CompletableFuture;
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
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-814 T4~T7. 하루 목표 판정이 발행 기록을 거쳐 식단 스트릭에 닿는 경로를 운영과 같은 MySQL 8.4에서 본다. 스키마는 Flyway가
 * 실제 마이그레이션으로 만든다.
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
class DailyGoalStreakDurableMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final String HANDLER = "growth.streak-on-daily-goal-judged";
    private static final long MEMBER = 814_001L;
    private static final LocalDate DAY = LocalDate.of(2026, 10, 21);
    private static final LocalDateTime JUDGED_AT = LocalDateTime.of(2026, 10, 22, 0, 0);

    @Autowired private DailyGoalJudgeWriter writer;
    @Autowired private GrowthService growthService;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private DailyGoalRepository goals;
    @Autowired private GrowthRecordRepository growthRecords;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;
    @MockitoSpyBean private GrowthRecorder recorder;

    private long goalId;
    private int onTarget;

    @BeforeEach
    void setUp() {
        clean();
        growthService.start(MEMBER, DAY);
        CoachingPlan plan =
                plans.saveAndFlush(
                        CoachingPlan.byFormula(
                                MEMBER,
                                new PlanInput(
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        HealthGoal.LOSE,
                                        ActivityLevel.MODERATE),
                                new TargetCalculator(),
                                DAY));
        goalId = goals.saveAndFlush(DailyGoal.of(plan, DAY, DAY.plusDays(1))).getId();
        onTarget = plan.getTargetKcal().intValue();
    }

    @AfterEach
    void clean() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 두 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
        for (String table :
                List.of(
                        "growth_daily_judgment",
                        "growth_record",
                        "growth_member_lock",
                        "daily_goal",
                        "program")) {
            jdbc.update("delete from " + table + " where member_id = ?", MEMBER);
        }
    }

    // T4
    @Test
    void 판정_커밋과_발행_기록이_함께_남는다() {
        // 롤백하면 판정도 발행 기록도 없다
        transactionTemplate.executeWithoutResult(
                status -> {
                    writer.judge(goalId, onTarget, JUDGED_AT);
                    assertThat(publications()).hasSize(1);
                    status.setRollbackOnly();
                });
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(goal().isJudged()).isFalse();
        assertThat(publications()).isEmpty();
        assertThat(dailyJudgments()).isZero();

        // 커밋 전에는 다른 연결에서 둘 다 보이지 않고, 커밋하면 둘 다 보인다
        transactionTemplate.executeWithoutResult(
                status -> {
                    writer.judge(goalId, onTarget, JUDGED_AT);
                    CompletableFuture.runAsync(
                                    () -> {
                                        assertThat(goal().isJudged()).isFalse();
                                        assertThat(publications()).isEmpty();
                                    })
                            .join();
                });
        assertThat(goal().isJudged()).isTrue();
        assertThat(publications()).hasSize(1);

        // MySQL JSON 칸의 본문이 되읽혀 스트릭까지 반영된다
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(1);
        assertReflectedOnce();
    }

    // T5
    @Test
    void 즉시_전달이_빠져도_릴레이가_스트릭을_반영한다() throws Exception {
        loseImmediateDelivery(() -> writer.judge(goalId, onTarget, JUDGED_AT));

        // 판정은 커밋되었지만 전달은 사라졌다
        assertThat(goal().isJudged()).isTrue();
        assertThat(publication().processedAt()).isNull();
        assertThat(dailyJudgments()).isZero();
        assertThat(dietStreak()).isZero();

        makeDue();
        relay();

        assertReflectedOnce();
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(2);
    }

    // T6. 반영을 커밋한 뒤 처리됨 표시 전에 서버가 꺼지면 같은 기록이 다시 온다
    @Test
    void 같은_이벤트가_두_번_와도_한_번만_반영된다() {
        writer.judge(goalId, onTarget, JUDGED_AT);
        EventExecutorIdle.waitFor(eventExecutor);
        assertReflectedOnce();

        jdbc.update(
                "update event_publication set processed_at = null where handler_id = ?", HANDLER);
        makeDue();
        relay();

        verify(recorder, times(2)).applyDaily(MEMBER, DAY, true);
        assertReflectedOnce();
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(2);
    }

    // T6. 커밋 직후 전달이 5초를 넘겨 릴레이의 전달과 겹친 상황이다
    @Test
    void 같은_이벤트의_두_전달이_동시에_돌아도_한_번만_반영된다() {
        // 두 전달이 모두 반영에 들어선 뒤에야 풀어 준다. 한쪽만 들어오면 장벽이 시간 초과로 깨져 테스트가 실패한다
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
                .applyDaily(eq(MEMBER), any(), anyBoolean());

        writer.judge(goalId, onTarget, JUDGED_AT);
        await().atMost(Duration.ofSeconds(5)).until(() -> bothInside.getNumberWaiting() == 1);
        makeDue();
        relay();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(bothInside.isBroken()).isFalse();
        verify(recorder, times(2)).applyDaily(MEMBER, DAY, true);
        // 두 전달 모두 예외 없이 끝났다
        assertThat(finished).hasValue(2);
        assertReflectedOnce();
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(2);
    }

    // T7. 쓰기까지 마친 뒤 트랜잭션 안에서 실패하게 해, 실패한 시도의 쓰기가 남지 않는 것도 본다
    @Test
    void 반영이_실패하면_다시_전달된다() {
        doAnswer(
                        invocation -> {
                            invocation.callRealMethod();
                            throw new IllegalStateException("테스트가 일부러 낸 반영 실패");
                        })
                .doCallRealMethod()
                .when(recorder)
                .applyDaily(eq(MEMBER), any(), anyBoolean());

        writer.judge(goalId, onTarget, JUDGED_AT);
        EventExecutorIdle.waitFor(eventExecutor);

        verify(recorder, times(1)).applyDaily(MEMBER, DAY, true);
        assertThat(dailyJudgments()).isZero();
        assertThat(dietStreak()).isZero();
        Publication failed = publication();
        assertThat(failed.processedAt()).isNull();
        assertThat(failed.attempts()).isEqualTo(1);
        assertThat(failed.nextAttemptAt()).isEqualTo(failed.createdAt().plusSeconds(5));

        makeDue();
        relay();

        verify(recorder, times(2)).applyDaily(MEMBER, DAY, true);
        assertReflectedOnce();
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(2);
    }

    /**
     * 서버가 커밋 직후 꺼진 상황을 만든다. 이벤트 작업자를 모두 붙잡아 두고 작업을 돌려 즉시 전달이 메모리 대기열에만 있게 한 뒤, 대기열을 비운다. 서버가 꺼지면
     * 대기열이 사라지는 것과 같다.
     */
    private void loseImmediateDelivery(Runnable commit) throws InterruptedException {
        EventExecutorIdle.waitFor(eventExecutor);
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int worker = 0; worker < pool.getCorePoolSize(); worker++) {
                eventExecutor.execute(
                        () -> {
                            occupied.countDown();
                            try {
                                release.await(30, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                        });
            }
            assertThat(occupied.await(10, TimeUnit.SECONDS)).isTrue();
            commit.run();
            // 사라질 전달이 실제로 대기열에 있었다
            assertThat(pool.getQueue()).hasSize(1);
            pool.getQueue().clear();
        } finally {
            release.countDown();
        }
        EventExecutorIdle.waitFor(eventExecutor);
    }

    /** 다음 시도 시각이 지난 것으로 만든다 */
    private void makeDue() {
        assertThat(
                        jdbc.update(
                                "update event_publication set next_attempt_at = ?"
                                        + " where handler_id = ? and processed_at is null",
                                LocalDateTime.of(2026, 1, 1, 0, 0),
                                HANDLER))
                .isEqualTo(1);
    }

    /** 릴레이 한 회차를 돌리고 넘긴 전달이 끝날 때까지 기다린다. 릴레이는 global.event 밖에서 보이지 않으므로 빈 이름으로 부른다 */
    private void relay() {
        Integer submitted =
                ReflectionTestUtils.invokeMethod(context.getBean("eventPublicationRelay"), "relay");
        assertThat(submitted).isEqualTo(1);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
    }

    private void assertReflectedOnce() {
        assertThat(dailyJudgments()).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select is_achieved from growth_daily_judgment"
                                        + " where member_id = ? and goal_date = ?",
                                Boolean.class,
                                MEMBER,
                                DAY))
                .isTrue();
        assertThat(dietStreak()).isEqualTo(1);
    }

    private DailyGoal goal() {
        return goals.findById(goalId).orElseThrow();
    }

    private int dietStreak() {
        return growthRecords.findByMemberId(MEMBER).orElseThrow().getDietStreak().getCurrent();
    }

    private int dailyJudgments() {
        return jdbc.queryForObject(
                "select count(*) from growth_daily_judgment where member_id = ?",
                Integer.class,
                MEMBER);
    }

    private Publication publication() {
        List<Publication> rows = publications();
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private List<Publication> publications() {
        return jdbc.query(
                "select attempts, next_attempt_at, processed_at, created_at from event_publication"
                        + " where handler_id = ? and json_extract(payload, '$.memberId') = ?",
                (rs, n) ->
                        new Publication(
                                rs.getInt("attempts"),
                                rs.getObject("next_attempt_at", LocalDateTime.class),
                                rs.getObject("processed_at", LocalDateTime.class),
                                rs.getObject("created_at", LocalDateTime.class)),
                HANDLER,
                MEMBER);
    }

    /** 발행 기록 한 줄에서 테스트가 보는 값이다 */
    private record Publication(
            int attempts,
            LocalDateTime nextAttemptAt,
            LocalDateTime processedAt,
            LocalDateTime createdAt) {}
}
