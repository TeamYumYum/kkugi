package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-499 X6~X8. 다시 계산과 직접 수정이 주간 배치와 겹칠 때를 운영과 같은 MySQL 8.4에서 본다. 세 경로는 같은 쓰기 규칙(잠금 순서,
 * 버전 비교)을 지난다. 계산 서버는 가짜이고, 래치로 "계산하는 중"을 붙잡는다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class TargetChangeConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 95_002L;
    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final LocalDate STARTED = LocalDate.of(2026, 10, 19);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    @Autowired private CoachingPlanService planService;
    @Autowired private PlanAdjustmentService adjustmentService;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private DailyGoalRepository dailyGoals;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TransactionTemplate transactionTemplate;
    @MockitoBean private PlanAdjuster adjuster;
    @MockitoBean private CoachingToday today;
    @MockitoBean private MemberProfileQueryService memberProfiles;

    @BeforeEach
    void setUp() {
        when(today.get()).thenReturn(MONDAY);
        when(today.weekStart()).thenReturn(MONDAY);
        when(memberProfiles.findProfile(A))
                .thenReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        "LOSE",
                                        "MODERATE")));
        plans.saveAndFlush(CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), STARTED));
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from program where member_id = ?", A);
        jdbcTemplate.update("delete from daily_goal where member_id = ?", A);
        jdbcTemplate.update("delete from plan_adjustment where member_id = ?", A);
    }

    @Test
    void manualEditDuringRecalcCalculation() throws Exception {
        // X6. 다시 계산이 계산 서버를 기다리는 사이 다른 기기에서 직접 고친다
        CountDownLatch calculating = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            calculating.countDown();
                            release.await(10, TimeUnit.SECONDS);
                            return adjusted("1600.0");
                        });

        CompletableFuture<Void> recalc =
                CompletableFuture.runAsync(() -> planService.choose(A, true));
        assertThat(calculating.await(10, TimeUnit.SECONDS)).isTrue();

        // 다시 계산은 계산하는 동안 잠금을 쥐지 않는다. 그래서 직접 수정이 기다리지 않고 끝난다
        CompletableFuture.supplyAsync(() -> planService.changeTarget(A, 1700))
                .get(3, TimeUnit.SECONDS);

        release.countDown();
        assertThatThrownBy(() -> recalc.get(10, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .cause()
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        CoachingPlan open = onlyOpen();
        assertThat(open.getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1700");
    }

    // 다시 계산 둘이 같은 계획을 읽고 함께 쓰면 하나만 반영되고 늦은 쪽은 409다. H2는 잠금을 기다린 뒤의 답이 달라 여기서 본다
    @Test
    void recalcDuringRecalcCalculation() {
        CyclicBarrier bothRead = new CyclicBarrier(2);
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            bothRead.await(10, TimeUnit.SECONDS);
                            return adjusted("1600.0");
                        });
        Runnable recalculate = () -> planService.choose(A, true);
        Executor newThread = command -> new Thread(command).start();

        CompletableFuture<Void> first = CompletableFuture.runAsync(recalculate, newThread);
        CompletableFuture<Void> second = CompletableFuture.runAsync(recalculate, newThread);
        List<Throwable> failures =
                Stream.of(first, second)
                        .map(future -> future.handle((done, failure) -> failure).join())
                        .filter(Objects::nonNull)
                        .toList();

        assertThat(failures)
                .singleElement()
                .extracting(Throwable::getCause)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));
        assertThat(onlyOpen().getTargetKcal()).isEqualByComparingTo("1600.0");
    }

    @Test
    void recalcDuringBatchCalculation() throws Exception {
        // X7. 배치가 계산하는 사이 회원이 다시 계산을 끝낸다. 배치 결과는 버린다
        CountDownLatch calculating = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            if (calls.getAndIncrement() == 0) {
                                calculating.countDown();
                                release.await(10, TimeUnit.SECONDS);
                                return adjusted("1700.0");
                            }
                            return adjusted("1650.0");
                        });

        CompletableFuture<WeeklyAdjustResult> batch =
                CompletableFuture.supplyAsync(() -> adjustmentService.adjustWeekly(A));
        assertThat(calculating.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture.runAsync(() -> planService.choose(A, true)).get(3, TimeUnit.SECONDS);

        release.countDown();
        assertThat(batch.get(10, TimeUnit.SECONDS)).isEqualTo(WeeklyAdjustResult.DISCARDED);

        CoachingPlan open = onlyOpen();
        assertThat(open.getSource()).isEqualTo(PlanSource.WEEKLY);
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1650.0");
        assertThat(outcomes()).containsExactly(PlanAdjustmentOutcome.DISCARDED.name());
    }

    @Test
    void manualEditDuringBatchWriteWaits() throws Exception {
        // X8. 배치의 쓰기 트랜잭션이 잠금을 쥔 사이 직접 수정이 온다. 같은 순서(오늘 목표 → 계획)로 잠그므로 기다렸다가 진행하고, 교착은 없다
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> batchWrite =
                CompletableFuture.runAsync(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            dailyGoals.findForUpdate(A, MONDAY);
                                            plans.findOpenForUpdate(A).orElseThrow();
                                            locked.countDown();
                                            try {
                                                release.await(10, TimeUnit.SECONDS);
                                            } catch (InterruptedException e) {
                                                Thread.currentThread().interrupt();
                                            }
                                        }));
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        CompletableFuture<CoachingPlan> manualEdit =
                CompletableFuture.supplyAsync(() -> planService.changeTarget(A, 1700));
        Thread.sleep(1_000);
        assertThat(manualEdit).isNotDone();

        release.countDown();
        batchWrite.get(10, TimeUnit.SECONDS);
        assertThat(manualEdit.get(10, TimeUnit.SECONDS).getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(onlyOpen().getTargetKcal()).isEqualByComparingTo("1700");
    }

    @Test
    void manualEditWithoutTodayGoalDoesNotDeadlock() throws Exception {
        // X9(리뷰). 오늘 하루 목표가 아직 없다. 다른 쓰기(배치·다시 계산)가 없는 행을 잠가 갭 락을 쥔 뒤 계획 행을 잠그러 간다. 직접 수정이 계획 행을
        // 쥔 채 그 갭에 하루 목표를 넣으려 하면 서로 기다린다. 직접 수정은 잠그기 전에 하루 목표를 만들어 이 순환을 피한다
        CountDownLatch gapLocked = new CountDownLatch(1);
        CompletableFuture<Void> otherWrite =
                CompletableFuture.runAsync(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            assertThat(dailyGoals.findForUpdate(A, MONDAY))
                                                    .isEmpty();
                                            gapLocked.countDown();
                                            sleep(1_000);
                                            plans.findOpenForUpdate(A).orElseThrow();
                                        }));
        assertThat(gapLocked.await(10, TimeUnit.SECONDS)).isTrue();

        CoachingPlan edited =
                CompletableFuture.supplyAsync(() -> planService.changeTarget(A, 1700))
                        .get(20, TimeUnit.SECONDS);

        otherWrite.get(20, TimeUnit.SECONDS);
        assertThat(edited.getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(onlyOpen().getTargetKcal()).isEqualByComparingTo("1700");
        // 오늘 하루 목표는 옛 값으로 만들어졌다
        assertThat(dailyGoals.findByMemberIdAndGoalDate(A, MONDAY).orElseThrow().getTargetKcal())
                .isNotEqualByComparingTo("1700");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private CoachingPlan onlyOpen() {
        List<CoachingPlan> open =
                plans.findAll().stream()
                        .filter(p -> p.getMemberId() == A && p.getEndedOn() == null)
                        .toList();
        assertThat(open).hasSize(1);
        return open.getFirst();
    }

    private List<String> outcomes() {
        return jdbcTemplate.queryForList(
                "select outcome from plan_adjustment where member_id = ?", String.class, A);
    }

    private static AdjustOutcome.Adjusted adjusted(String target) {
        return new AdjustOutcome.Adjusted(
                new BigDecimal(target),
                new EstimateState(2100.0, 70_000.0),
                new AdjustmentBasis(
                        2000, 12, 7, -0.14, 2100.0, new BigDecimal(target), null, false, null));
    }
}
