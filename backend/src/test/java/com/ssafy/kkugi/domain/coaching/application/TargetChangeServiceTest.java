package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-499 T1~T11. 다시 계산(세 단계)과 직접 수정. 저장소는 H2, 계산 서버와 오늘 날짜는 가짜다.
@SpringBootTest
class TargetChangeServiceTest {

    private static final long A = 94_982L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 10);
    private static final LocalDate STARTED = LocalDate.of(2026, 10, 19);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    @Autowired private CoachingPlanService service;
    @Autowired private CoachingPlanWriter planWriter;
    @Autowired private DailyGoalService dailyGoalService;
    @Autowired private CoachingPlanRepository plans;
    @Autowired private DailyGoalRepository dailyGoals;
    @Autowired private PlanAdjustmentRepository adjustments;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private io.micrometer.core.instrument.MeterRegistry meterRegistry;
    @MockitoBean private PlanAdjuster adjuster;
    @MockitoBean private CoachingToday today;
    @MockitoBean private MemberProfileQueryService memberProfiles;

    @BeforeEach
    void setUp() {
        on(TODAY);
        when(today.now()).thenReturn(TODAY.atTime(9, 0).atOffset(ZoneOffset.ofHours(9)));
        profile("LOSE");
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from program where member_id = ?", A);
        jdbcTemplate.update("delete from daily_goal where member_id = ?", A);
        jdbcTemplate.update("delete from plan_adjustment where member_id = ?", A);
    }

    // ---- 다시 계산 ----

    @Test
    void adjustedOpensWeeklyAndRetargetsToday() {
        seedWeekly("1600.0");
        dailyGoalService.get(A, TODAY);
        planWriter.requestRecalc(A, LocalDateTime.of(2026, 11, 10, 8, 0));
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.choose(A, true);

        CoachingPlan open = open();
        assertThat(open.getSource()).isEqualTo(PlanSource.WEEKLY);
        assertThat(open.getTargetKcal()).isEqualByComparingTo("1700.0");
        assertThat(open.isRecalcPending()).isFalse();
        assertThat(todayTarget()).isEqualByComparingTo("1700.0");
        // 다시 계산은 주간 조정 횟수에 세지 않는다(정책 4)
        assertThat(adjustments.existsByMemberIdAndWeekStartDate(A, LocalDate.of(2026, 11, 9)))
                .isFalse();
    }

    @Test
    void recalcOverridesManualPlan() {
        CoachingPlan first = seedWeekly("1600.0");
        jdbcTemplate.update(
                "update program set source = 'MANUAL', target_kcal = 1900 where id = ?",
                first.getId());
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));

        service.choose(A, true);

        assertThat(open().getSource()).isEqualTo(PlanSource.WEEKLY);
        assertThat(open().getTargetKcal()).isEqualByComparingTo("1700.0");
    }

    @Test
    void heldFallsBackToFormulaWithCurrentProfile() {
        CoachingPlan first = seedWeekly("1600.0");
        dailyGoalService.get(A, TODAY);
        profile("GAIN");
        when(adjuster.adjust(any()))
                .thenReturn(
                        new AdjustOutcome.Held(
                                first.getEstimate(), basis("1600.0", "NOT_ENOUGH_RECORDS")));

        service.choose(A, true);

        BigDecimal formula =
                new TargetCalculator().calculate(withGoal(HealthGoal.GAIN), TODAY).targetKcal();
        CoachingPlan open = open();
        assertThat(open.getSource()).isEqualTo(PlanSource.FORMULA);
        assertThat(open.getCalcInput().healthGoal()).isEqualTo(HealthGoal.GAIN);
        assertThat(open.getTargetKcal()).isEqualByComparingTo(formula);
        assertThat(todayTarget()).isEqualByComparingTo(formula);
    }

    @Test
    void failedKeepsPlanAndPending() {
        CoachingPlan first = seedWeekly("1600.0");
        planWriter.requestRecalc(A, LocalDateTime.of(2026, 11, 10, 8, 0));
        when(adjuster.adjust(any())).thenReturn(new AdjustOutcome.Failed("UNREACHABLE"));

        assertThatThrownBy(() -> service.choose(A, true))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.COACHING_RECALC_UNAVAILABLE));

        assertThat(open().getId()).isEqualTo(first.getId());
        assertThat(open().isRecalcPending()).isTrue();
    }

    @Test
    void staleSnapshotIsConflict() {
        // 계산하는 사이 프로필이 바뀌어 같은 행에 대기가 켜졌다. 옛 프로필로 계산한 결과는 쓰지 않는다(D4)
        CoachingPlan first = seedWeekly("1600.0");
        when(adjuster.adjust(any()))
                .thenAnswer(
                        invocation -> {
                            planWriter.requestRecalc(A, LocalDateTime.of(2026, 11, 10, 9, 1));
                            return adjusted("1700.0");
                        });

        assertThatThrownBy(() -> service.choose(A, true))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.CONFLICT));

        assertThat(open().getId()).isEqualTo(first.getId());
        assertThat(open().isRecalcPending()).isTrue();
    }

    @Test
    void noOpenPlanCreatesFromProfile() {
        service.choose(A, true);

        assertThat(open().getSource()).isEqualTo(PlanSource.FORMULA);
        verify(adjuster, never()).adjust(any());
    }

    // ---- 직접 수정 ----

    @Test
    void opensManualFromTomorrow() {
        seedWeekly("1600.0");

        CoachingPlan changed = service.changeTarget(A, 1700);

        assertThat(changed.getSource()).isEqualTo(PlanSource.MANUAL);
        assertThat(changed.getTargetKcal()).isEqualByComparingTo("1700");
        assertThat(changed.getBasis().recommendedKcal()).isEqualByComparingTo("1600.0");
        // 오늘 하루 목표가 없었으므로 옛 값으로 먼저 만들어졌다
        assertThat(todayTarget()).isEqualByComparingTo("1600.0");
        on(TODAY.plusDays(1));
        assertThat(dailyGoalService.get(A, TODAY.plusDays(1)).getTargetKcal())
                .isEqualByComparingTo("1700");
    }

    @Test
    void rangeBoundariesAreInclusive() {
        seedWeekly("1600.0");

        assertOutOfRange(1279);
        assertOutOfRange(1921);
        assertThat(service.changeTarget(A, 1280).getTargetKcal()).isEqualByComparingTo("1280");
        assertThat(service.changeTarget(A, 1920).getTargetKcal()).isEqualByComparingTo("1920");
    }

    @Test
    void genderFloorIsEnforced() {
        seedWeekly("1300.0");

        assertOutOfRange(1199);
        assertThat(service.changeTarget(A, 1200).getTargetKcal()).isEqualByComparingTo("1200");
    }

    @Test
    void legacyPlanUsesTargetAsRecommendation() {
        CoachingPlan first = seedWeekly("1600.0");
        jdbcTemplate.update(
                "update program set basis = null, target_kcal = 1800 where id = ?", first.getId());

        CoachingPlan legacy = open();
        assertThat(legacy.manualRange().minKcal()).isEqualTo(1440);
        assertThat(legacy.manualRange().maxKcal()).isEqualTo(2160);
    }

    @Test
    void judgedTodayGoalStays() {
        seedWeekly("1600.0");
        DailyGoal goal = dailyGoalService.get(A, TODAY);
        goal.judge(1500, LocalDateTime.of(2026, 11, 10, 0, 0));
        dailyGoals.saveAndFlush(goal);

        service.changeTarget(A, 1700);

        assertThat(todayTarget()).isEqualByComparingTo("1600.0");
        assertThat(open().getSource()).isEqualTo(PlanSource.MANUAL);
    }

    // ---- 리뷰 반영 ----

    @Test
    void repeatedRecalcStartsFromSameAnchor() {
        // 출발점 고정. 연달아 눌러도 같은 출발 목표와 출발 추정을 보내고, 추정을 학습해 남기지 않는다
        seedWeekly("1600.0");
        when(adjuster.adjust(any())).thenReturn(adjusted("1750.0")).thenReturn(adjusted("1750.0"));

        service.choose(A, true);
        service.choose(A, true);

        ArgumentCaptor<PlanAdjuster.Request> sent =
                ArgumentCaptor.forClass(PlanAdjuster.Request.class);
        verify(adjuster, times(2)).adjust(sent.capture());
        assertThat(sent.getAllValues())
                .allSatisfy(
                        request -> {
                            assertThat(request.previousTargetKcal()).isEqualByComparingTo("1600.0");
                            assertThat(request.estimate())
                                    .isEqualTo(new EstimateState(2100.0, 70_000.0));
                        });
        assertThat(open().getEstimate()).isEqualTo(new EstimateState(2100.0, 70_000.0));
        assertThat(open().getBasis().anchorTargetKcal()).isEqualByComparingTo("1600.0");
    }

    @Test
    void legacyManualEditKeepsRecommendation() {
        // 근거가 없는 옛 계획을 고쳐도 다음 수정의 범위는 옛 목표(1,800) 기준이다
        CoachingPlan first = seedWeekly("1600.0");
        jdbcTemplate.update(
                "update program set basis = null, target_kcal = 1800 where id = ?", first.getId());

        CoachingPlan edited = service.changeTarget(A, 2100);

        assertThat(edited.recommendedKcal()).isEqualByComparingTo("1800");
        assertThat(edited.manualRange().maxKcal()).isEqualTo(2160);
    }

    @Test
    void sameValueTwiceKeepsOneVersion() {
        seedWeekly("1600.0");

        CoachingPlan first = service.changeTarget(A, 1700);
        CoachingPlan second = service.changeTarget(A, 1700);

        assertThat(second.getId()).isEqualTo(first.getId());
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select count(*) from program where member_id = ?",
                                Integer.class,
                                A))
                .isEqualTo(2);
    }

    @Test
    void unjudgedTodayGoalStays() {
        seedWeekly("1600.0");
        dailyGoalService.get(A, TODAY);

        service.changeTarget(A, 1700);

        assertThat(todayTarget()).isEqualByComparingTo("1600.0");
    }

    // S15P31E101-593 T4. 다시 계산과 직접 수정이 잠금 대기 시간을 경로별로 남긴다
    @Test
    void recalcAndManualRecordLockWait() {
        seedWeekly("1600.0");
        when(adjuster.adjust(any())).thenReturn(adjusted("1700.0"));
        long recalcBefore = lockWaits("recalc");
        long manualBefore = lockWaits("manual");

        service.choose(A, true);
        service.changeTarget(A, 1650);

        assertThat(lockWaits("recalc")).isEqualTo(recalcBefore + 1);
        assertThat(lockWaits("manual")).isEqualTo(manualBefore + 1);
    }

    private long lockWaits(String path) {
        io.micrometer.core.instrument.Timer timer =
                meterRegistry.find(PlanLocks.METRIC).tag("path", path).timer();
        return timer == null ? 0 : timer.count();
    }

    private void assertOutOfRange(int kcal) {
        assertThatThrownBy(() -> service.changeTarget(A, kcal))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.COACHING_TARGET_OUT_OF_RANGE));
    }

    private void on(LocalDate day) {
        when(today.get()).thenReturn(day);
        when(today.weekStart()).thenReturn(LocalDate.of(2026, 11, 9));
    }

    private void profile(String goal) {
        when(memberProfiles.findProfile(A))
                .thenReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        goal,
                                        "MODERATE")));
    }

    private static PlanInput withGoal(HealthGoal goal) {
        return new PlanInput(
                INPUT.gender(),
                INPUT.birthDate(),
                INPUT.heightCm(),
                INPUT.weightKg(),
                goal,
                INPUT.activityLevel());
    }

    /** 추천값이 {@code recommended}인 주간 버전을 연다. */
    private CoachingPlan seedWeekly(String recommended) {
        BigDecimal target = new BigDecimal(recommended);
        return plans.saveAndFlush(
                CoachingPlan.weekly(
                        A,
                        INPUT,
                        target,
                        new TargetCalculator().ratioFor(INPUT, target),
                        new EstimateState(2100.0, 70_000.0),
                        basis(recommended, null),
                        STARTED));
    }

    private CoachingPlan open() {
        return plans.findByMemberIdAndEndedOnIsNull(A).orElseThrow();
    }

    private BigDecimal todayTarget() {
        return dailyGoals.findByMemberIdAndGoalDate(A, TODAY).orElseThrow().getTargetKcal();
    }

    private static AdjustOutcome.Adjusted adjusted(String target) {
        return new AdjustOutcome.Adjusted(
                new BigDecimal(target), new EstimateState(2050.0, 60_000.0), basis(target, null));
    }

    private static AdjustmentBasis basis(String recommended, String holdReason) {
        return new AdjustmentBasis(
                2000, 12, 7, -0.14, 2100.0, new BigDecimal(recommended), holdReason, false, null);
    }
}
