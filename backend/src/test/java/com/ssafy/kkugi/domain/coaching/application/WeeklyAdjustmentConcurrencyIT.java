package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
 * 플랜 S15P31E101-498 X2~X5. 운영과 같은 MySQL 8.4에서 잠금과 유일 키를 확인한다. H2는 잠금 동작이 달라 이 경쟁을 증명하지 못한다. 스키마는
 * Flyway가 실제 마이그레이션으로 만든다. 계산 서버는 가짜이고, 래치로 "계산하는 중"을 원하는 만큼 붙잡는다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class WeeklyAdjustmentConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 95_001L;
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

    @Autowired private PlanAdjustmentService service;
    @Autowired private CoachingPlanRepository plans;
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
    void manualEditDuringCalculationIsKept() throws Exception {
        // X2·X5. 배치가 계산하는 사이 회원이 직접 고친다
        CountDownLatch calculating = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            calculating.countDown();
                            release.await(10, TimeUnit.SECONDS);
                            return adjusted("1700.0");
                        });

        CompletableFuture<WeeklyAdjustResult> batch =
                CompletableFuture.supplyAsync(() -> service.adjustWeekly(A));
        assertThat(calculating.await(10, TimeUnit.SECONDS)).isTrue();

        // X5. 계산하는 동안 배치는 계획 행 잠금을 쥐고 있지 않다. 그래서 회원의 쓰기가 기다리지 않고 끝난다
        CompletableFuture<Void> manualEdit =
                CompletableFuture.runAsync(() -> openManualVersion("1800"));
        manualEdit.get(3, TimeUnit.SECONDS);

        release.countDown();
        assertThat(batch.get(10, TimeUnit.SECONDS)).isEqualTo(WeeklyAdjustResult.DISCARDED);

        // X2. 회원이 고친 값이 남고, 열린 버전은 하나다
        List<CoachingPlan> open =
                plans.findAll().stream()
                        .filter(p -> p.getMemberId() == A && p.getEndedOn() == null)
                        .toList();
        assertThat(open).hasSize(1);
        assertThat(open.getFirst().getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(open.getFirst().getTargetKcal()).isEqualByComparingTo("1800");
        assertThat(outcomes()).containsExactly(PlanAdjustmentOutcome.DISCARDED.name());
    }

    @Test
    void twoBatchesInParallelAdjustOnce() throws Exception {
        // X3. 같은 회원을 두 실행이 동시에 처리한다. 둘 다 "아직 안 했다"를 본 뒤 계산에 들어간다
        CyclicBarrier bothCalculating = new CyclicBarrier(2);
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            bothCalculating.await(10, TimeUnit.SECONDS);
                            return adjusted("1700.0");
                        });

        CompletableFuture<WeeklyAdjustResult> first =
                CompletableFuture.supplyAsync(() -> service.adjustWeekly(A));
        CompletableFuture<WeeklyAdjustResult> second =
                CompletableFuture.supplyAsync(() -> service.adjustWeekly(A));

        List<WeeklyAdjustResult> results =
                List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));
        assertThat(results).containsOnlyOnce(WeeklyAdjustResult.ADJUSTED);
        assertThat(results).contains(WeeklyAdjustResult.SKIPPED);
        assertThat(outcomes()).containsExactly(PlanAdjustmentOutcome.ADJUSTED.name());
        assertThat(versions()).isEqualTo(2);
    }

    @Test
    void calculationFailureKeepsTargetAndRetries() {
        // X4. 첫 실행은 계산 서버가 실패해 기록을 남기지 않는다. 다시 돌면 조정된다
        AtomicInteger calls = new AtomicInteger();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation ->
                                calls.getAndIncrement() == 0
                                        ? new AdjustOutcome.Failed("UNREACHABLE")
                                        : adjusted("1700.0"));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.FAILED);
        assertThat(outcomes()).isEmpty();
        assertThat(versions()).isEqualTo(1);

        assertThat(plans.findMemberIdsToAdjust(MONDAY)).contains(A);
        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.ADJUSTED);
        assertThat(outcomes()).containsExactly(PlanAdjustmentOutcome.ADJUSTED.name());
        // S15P31E101-586 리뷰 U2. 배치 대상 쿼리를 MySQL에서도 확인한다. 실패 뒤에는 대상이고, 기록이 남으면 빠진다
        assertThat(plans.findMemberIdsToAdjust(MONDAY)).doesNotContain(A);
    }

    /** 다른 트랜잭션에서 열린 버전을 닫고 회원이 고친 새 버전을 연다. 직접 수정 API(S15P31E101-499)가 할 일을 흉내 낸다. */
    private void openManualVersion(String targetKcal) {
        Long nextId =
                transactionTemplate.execute(
                        status -> {
                            CoachingPlan open = plans.findOpenForUpdate(A).orElseThrow();
                            open.close(MONDAY);
                            plans.flush();
                            return plans.saveAndFlush(
                                            CoachingPlan.byFormula(
                                                    A, INPUT, new TargetCalculator(), MONDAY))
                                    .getId();
                        });
        jdbcTemplate.update(
                "update program set source = 'MANUAL', target_kcal = ? where id = ?",
                new BigDecimal(targetKcal),
                nextId);
    }

    private List<String> outcomes() {
        return jdbcTemplate.queryForList(
                "select outcome from plan_adjustment where member_id = ?", String.class, A);
    }

    private int versions() {
        return jdbcTemplate.queryForObject(
                "select count(*) from program where member_id = ?", Integer.class, A);
    }

    private static AdjustOutcome.Adjusted adjusted(String target) {
        return new AdjustOutcome.Adjusted(
                new BigDecimal(target),
                new EstimateState(2100.0, 70_000.0),
                new AdjustmentBasis(
                        2000, 12, 7, -0.14, 2100.0, new BigDecimal(target), null, false, null));
    }
}
