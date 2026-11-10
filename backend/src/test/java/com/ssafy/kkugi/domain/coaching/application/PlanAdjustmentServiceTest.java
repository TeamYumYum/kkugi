package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustment;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-498 T1~T9. 저장소는 H2(엔티티 스키마), 계산 서버와 오늘 날짜는 가짜다.
@SpringBootTest
class PlanAdjustmentServiceTest {

    private static final long A = 94_981L;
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
    private static final MemberProfileSnapshot PROFILE =
            new MemberProfileSnapshot(
                    "FEMALE",
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    "LOSE",
                    "MODERATE");

    @Autowired private PlanAdjustmentService service;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private DailyGoalRepository dailyGoals;
    @Autowired private PlanAdjustmentRepository adjustments;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private CoachingPlanWriter planWriter;
    @Autowired private io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @MockitoBean private PlanAdjuster adjuster;
    @MockitoBean private CoachingToday today;
    @MockitoBean private MemberProfileQueryService memberProfiles;

    @BeforeEach
    void setUp() {
        on(MONDAY);
        when(memberProfiles.findProfile(A)).thenReturn(Optional.of(PROFILE));
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from program where member_id = ?", A);
        jdbcTemplate.update("delete from daily_goal where member_id = ?", A);
        jdbcTemplate.update("delete from plan_adjustment where member_id = ?", A);
    }

    // S15P31E101-593 T3. 주간 쓰기가 잠금 대기 시간을 path=weekly로 남긴다
    @Test
    void weeklyWriteRecordsLockWait() {
        seedPlan();
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));
        long before = lockWaits("weekly");

        service.adjustWeekly(A);

        assertThat(lockWaits("weekly")).isEqualTo(before + 1);
    }

    private long lockWaits(String path) {
        io.micrometer.core.instrument.Timer timer =
                meterRegistry.find(PlanLocks.METRIC).tag("path", path).timer();
        return timer == null ? 0 : timer.count();
    }

    @Test
    void adjustedOpensWeeklyVersion() {
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.ADJUSTED);

        assertThat(plans.findById(first.getId()).orElseThrow().getEndedOn()).isEqualTo(MONDAY);
        CoachingPlan open = plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
        assertThat(open.getSource()).isEqualTo(PlanSource.WEEKLY);
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1700.0");
        assertThat(open.getStartedOn()).isEqualTo(MONDAY);
        assertThat(open.getEstimate()).isEqualTo(new EstimateState(2100.0, 70_000.0));
        assertThat(onlyRecord().getOutcome()).isEqualTo(PlanAdjustmentOutcome.ADJUSTED);
        assertThat(onlyRecord().getProgramId()).isEqualTo(open.getId());
    }

    @Test
    void heldKeepsTargetAndRefreshesBasis() {
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any()))
                .thenReturn(
                        new AdjustOutcome.Held(
                                first.getEstimate(), basis("1668.0", "NOT_ENOUGH_RECORDS")));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.HELD);

        CoachingPlan open = plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
        assertThat(open.getId()).isEqualTo(first.getId());
        assertThat(open.getTargetKcal()).isEqualByComparingTo(first.getTargetKcal());
        assertThat(open.getBasis().holdReason()).isEqualTo("NOT_ENOUGH_RECORDS");
        assertThat(onlyRecord().getOutcome()).isEqualTo(PlanAdjustmentOutcome.HELD);
    }

    @Test
    void manualPlanIsNotOverwritten() {
        CoachingPlan first = seedPlan();
        jdbcTemplate.update(
                "update program set source = 'MANUAL', target_kcal = 1800 where id = ?",
                first.getId());
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.MANUAL_KEPT);

        CoachingPlan open = plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
        assertThat(open.getId()).isEqualTo(first.getId());
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1800");
        assertThat(open.getBasis().recommendedKcal()).isEqualByComparingTo("1700.0");
        assertThat(onlyRecord().getOutcome()).isEqualTo(PlanAdjustmentOutcome.MANUAL_KEPT);
    }

    @Test
    void failedLeavesNoRecord() {
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any())).thenReturn(new AdjustOutcome.Failed("UNREACHABLE"));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.FAILED);

        assertThat(plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow().getId())
                .isEqualTo(first.getId());
        assertThat(adjustments.existsByMemberIdAndWeekStartDate(A, MONDAY)).isFalse();
    }

    @Test
    void skipsWhenAlreadyAdjustedThisWeek() {
        seedPlan();
        adjustments.saveAndFlush(
                PlanAdjustment.of(
                        A, MONDAY, PlanAdjustmentOutcome.HELD, "NOT_ENOUGH_RECORDS", null));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.SKIPPED);

        verify(adjuster, never()).adjust(any());
    }

    @Test
    void legacyPlanStartsFromCalcInput() {
        CoachingPlan first = seedPlan();
        jdbcTemplate.update(
                "update program set estimate = null, basis = null where id = ?", first.getId());
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.adjustWeekly(A);

        EstimateState expected = new TargetCalculator().calculate(INPUT, MONDAY).estimate();
        assertThat(sentRequest().estimate()).isEqualTo(expected);
    }

    @Test
    void bodyChangeResetsVariance() {
        CoachingPlan first = seedPlan();
        jdbcTemplate.update(
                // H2는 JSON 열에 문자열을 넣을 때 FORMAT JSON이 있어야 JSON 값으로 저장한다
                "update program set estimate = ? FORMAT JSON where id = ?",
                "{\"tdeeKcal\":2100.0,\"variance\":40000.0}",
                first.getId());
        when(memberProfiles.findProfile(A))
                .thenReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("165"),
                                        new BigDecimal("60"),
                                        "LOSE",
                                        "MODERATE")));
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.adjustWeekly(A);

        assertThat(sentRequest().estimate())
                .isEqualTo(new EstimateState(2100.0, EstimateState.INITIAL_VARIANCE));
    }

    @Test
    void todayGoalIsRetargeted() {
        CoachingPlan first = seedPlan();
        dailyGoals.saveAndFlush(DailyGoal.of(first, MONDAY, MONDAY));
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.adjustWeekly(A);

        assertThat(dailyGoals.findByMemberIdAndGoalDate(A, MONDAY).orElseThrow().getTargetKcal())
                .isEqualByComparingTo("1700.0");
    }

    @Test
    void tuesdayRunIsSameWeek() {
        seedPlan();
        on(MONDAY.plusDays(1));
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.adjustWeekly(A);

        assertThat(onlyRecord().getWeekStartDate()).isEqualTo(MONDAY);
    }

    @Test
    void staleSnapshotIsDiscarded() {
        // T11. 계산하는 사이 회원이 직접 고쳐 새 버전이 열렸다. 옛 버전으로 계산한 결과는 버린다
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            openManualVersion(first, "1800");
                            return adjusted("1700.0");
                        });

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.DISCARDED);

        CoachingPlan open = plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
        assertThat(open.getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1800");
        assertThat(onlyRecord().getOutcome()).isEqualTo(PlanAdjustmentOutcome.DISCARDED);
        assertThat(onlyRecord().getReason()).isEqualTo("STALE");
    }

    @Test
    void lateDuplicateIsRolledBack() {
        // T12. 계산하는 사이 다른 실행이 같은 주를 먼저 기록했다. 늦은 쓰기는 통째로 롤백된다
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            adjustments.saveAndFlush(
                                    PlanAdjustment.of(
                                            A, MONDAY, PlanAdjustmentOutcome.HELD, "OTHER", null));
                            return adjusted("1700.0");
                        });

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.SKIPPED);

        assertThat(plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow().getId())
                .isEqualTo(first.getId());
        assertThat(onlyRecord().getReason()).isEqualTo("OTHER");
    }

    @Test
    void profileChangeDuringCalculationIsDiscarded() {
        // 리뷰 U1. 계산하는 사이 프로필이 바뀌어 같은 행에 재계산 대기가 켜졌다. 버전 ID는 같지만 옛 프로필로 계산한 결과다
        CoachingPlan first = seedPlan();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            planWriter.requestRecalc(A, LocalDateTime.of(2026, 11, 9, 0, 11));
                            return adjusted("1700.0");
                        });

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.DISCARDED);

        CoachingPlan open = plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
        assertThat(open.getId()).isEqualTo(first.getId());
        assertThat(open.isRecalcPending()).isTrue();
    }

    @Test
    void manualPlanUsesLastRecommendationAsPrevious() {
        // 리뷰 U2. 회원이 직접 고친 계획은 회원 값이 아니라 지난 추천값을 변화폭의 기준으로 보낸다
        CoachingPlan first = seedPlan();
        jdbcTemplate.update(
                "update program set source = 'MANUAL', target_kcal = 1900 where id = ?",
                first.getId());
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.adjustWeekly(A);

        assertThat(sentRequest().previousTargetKcal())
                .isEqualByComparingTo(first.getBasis().recommendedKcal());
    }

    @Test
    void heldStoresInputUsedForCalculation() {
        // 리뷰 U6. 키가 바뀐 회원이 유지돼도 이번 입력을 남겨, 다음 주에 불확실성이 또 되돌아가지 않는다
        CoachingPlan first = seedPlan();
        when(memberProfiles.findProfile(A))
                .thenReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("165"),
                                        new BigDecimal("60"),
                                        "LOSE",
                                        "MODERATE")));
        when(adjuster.adjust(any()))
                .thenReturn(
                        new AdjustOutcome.Held(
                                first.getEstimate(), basis("1668.0", "NOT_ENOUGH_RECORDS")));

        service.adjustWeekly(A);

        assertThat(plans.findById(first.getId()).orElseThrow().getCalcInput().heightCm())
                .isEqualByComparingTo("165");
    }

    @Test
    void judgedTodayGoalIsNotRetargeted() {
        // 리뷰 U8. 이미 판정된 오늘 하루 목표는 바꾸지 않는다(Q-COACH-03)
        CoachingPlan first = seedPlan();
        DailyGoal goal = DailyGoal.of(first, MONDAY, MONDAY);
        goal.judge(1500, LocalDateTime.of(2026, 11, 9, 0, 0));
        dailyGoals.saveAndFlush(goal);
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.ADJUSTED);

        assertThat(dailyGoals.findByMemberIdAndGoalDate(A, MONDAY).orElseThrow().getTargetKcal())
                .isEqualByComparingTo(first.getTargetKcal());
    }

    @Test
    void withdrawnBetweenReadAndWriteIsSkipped() {
        // 리뷰 U8. 읽은 뒤 탈퇴 삭제가 먼저 끝나면 쓸 계획이 없다. 아무것도 만들지 않는다
        seedPlan();
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            jdbcTemplate.update("delete from program where member_id = ?", A);
                            return adjusted("1700.0");
                        });

        assertThat(service.adjustWeekly(A)).isEqualTo(WeeklyAdjustResult.SKIPPED);

        assertThat(plans.findByMemberIdAndEndedOnIsNull(A)).isEmpty();
        assertThat(adjustments.existsByMemberIdAndWeekStartDate(A, MONDAY)).isFalse();
    }

    @Test
    void memberIdsToAdjustSkipsDoneAndClosed() {
        // S15P31E101-586 T1. 열린 계획이 있고 이번 주 기록이 없는 회원만 고른다. 지난주 기록만 있는 회원은 이번 주 대상이다(리뷰 U1)
        long done = A + 1;
        long closed = A + 2;
        long lastWeekOnly = A + 3;
        seedPlan();
        plans.saveAndFlush(CoachingPlan.byFormula(done, INPUT, new TargetCalculator(), STARTED));
        plans.saveAndFlush(
                CoachingPlan.byFormula(lastWeekOnly, INPUT, new TargetCalculator(), STARTED));
        CoachingPlan old =
                plans.saveAndFlush(
                        CoachingPlan.byFormula(closed, INPUT, new TargetCalculator(), STARTED));
        old.close(MONDAY);
        plans.saveAndFlush(old);
        adjustments.saveAndFlush(
                PlanAdjustment.of(
                        done, MONDAY, PlanAdjustmentOutcome.HELD, "NOT_ENOUGH_RECORDS", null));
        adjustments.saveAndFlush(
                PlanAdjustment.of(
                        lastWeekOnly,
                        MONDAY.minusWeeks(1),
                        PlanAdjustmentOutcome.HELD,
                        "NOT_ENOUGH_RECORDS",
                        null));
        try {
            assertThat(plans.findMemberIdsToAdjust(MONDAY))
                    .contains(A, lastWeekOnly)
                    .doesNotContain(done, closed);
        } finally {
            jdbcTemplate.update(
                    "delete from program where member_id in (?, ?, ?)", done, closed, lastWeekOnly);
            jdbcTemplate.update(
                    "delete from plan_adjustment where member_id in (?, ?)", done, lastWeekOnly);
        }
    }

    /** 다른 트랜잭션에서 열린 버전을 닫고 회원이 고친 새 버전을 연다. 직접 수정 API(S15P31E101-499)가 할 일을 흉내 낸다. */
    private void openManualVersion(CoachingPlan first, String targetKcal) {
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

    private void on(LocalDate day) {
        when(today.get()).thenReturn(day);
        when(today.weekStart()).thenReturn(MONDAY);
    }

    private CoachingPlan seedPlan() {
        return plans.saveAndFlush(
                CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), STARTED));
    }

    private PlanAdjustment onlyRecord() {
        List<PlanAdjustment> rows =
                adjustments.findAll().stream().filter(r -> r.getMemberId() == A).toList();
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private PlanAdjuster.Request sentRequest() {
        ArgumentCaptor<PlanAdjuster.Request> captor =
                ArgumentCaptor.forClass(PlanAdjuster.Request.class);
        verify(adjuster).adjust(captor.capture());
        return captor.getValue();
    }

    private static AdjustOutcome.Adjusted adjusted(String target) {
        return new AdjustOutcome.Adjusted(
                new BigDecimal(target), new EstimateState(2100.0, 70_000.0), basis(target, null));
    }

    private static AdjustmentBasis basis(String recommended, String holdReason) {
        return new AdjustmentBasis(
                2000, 12, 7, -0.14, 2100.0, new BigDecimal(recommended), holdReason, false, null);
    }
}
