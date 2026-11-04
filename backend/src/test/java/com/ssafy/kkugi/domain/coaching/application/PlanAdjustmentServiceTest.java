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
                2000, 12, 7, -0.14, 2100.0, new BigDecimal(recommended), holdReason, false);
    }
}
