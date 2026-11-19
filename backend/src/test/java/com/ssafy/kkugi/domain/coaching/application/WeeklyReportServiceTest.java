package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberSyntheticQueryService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;

// 플랜 S15P31E101-460 T7~T11. 기간, AI 호출 여부, 실패 대체, 이미 있는 리포트, 대상 회원을 본다.
class WeeklyReportServiceTest {

    private static final long MEMBER = 7L;
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 9);
    // 2026-11-16(월) 01:00 한국 시간. 지난주는 11/9~11/15다
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-11-15T16:00:00Z"), ZoneOffset.UTC);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    private final WeeklyReportRepository reports = mock(WeeklyReportRepository.class);
    private final CoachingPlanRepository plans = mock(CoachingPlanRepository.class);
    private final DailyGoalRepository dailyGoals = mock(DailyGoalRepository.class);
    private final WeightRecordRepository weights = mock(WeightRecordRepository.class);
    private final WeeklyWorkoutJudgmentRepository judgments =
            mock(WeeklyWorkoutJudgmentRepository.class);
    private final MealQueryService meals = mock(MealQueryService.class);
    private final WeeklyReportCommentWriter commentWriter = mock(WeeklyReportCommentWriter.class);
    private final WeeklyReportWriter writer = mock(WeeklyReportWriter.class);
    private final MemberSyntheticQueryService syntheticMembers =
            mock(MemberSyntheticQueryService.class);
    private WeeklyReportService service;

    @BeforeEach
    void setUp() {
        service =
                new WeeklyReportService(
                        reports,
                        plans,
                        dailyGoals,
                        weights,
                        judgments,
                        meals,
                        commentWriter,
                        writer,
                        syntheticMembers,
                        new CoachingToday(CLOCK));
        given(plans.findMemberIdsStartedOnOrBefore(WEEK.plusDays(6))).willReturn(List.of(MEMBER));
    }

    // T7
    @Test
    void 온보딩한_주는_온보딩일부터_일요일까지다() {
        LocalDate onboarded = LocalDate.of(2026, 11, 12);
        givenPlanStartedOn(onboarded);
        givenMeals(onboarded, 4, 1);
        given(commentWriter.write(any())).willReturn("잘했어요.");

        assertThat(service.createLastWeek()).isEqualTo(1);

        WeeklyReport saved = saved();
        assertThat(saved.getWeekStartDate()).isEqualTo(WEEK);
        assertThat(saved.getPeriodStartDate()).isEqualTo(onboarded);
        assertThat(saved.getContent().diet().periodDays()).isEqualTo(4);
        ArgumentCaptor<WeeklyReportCommentWriter.Request> request =
                ArgumentCaptor.forClass(WeeklyReportCommentWriter.Request.class);
        verify(commentWriter).write(request.capture());
        assertThat(request.getValue().periodDays()).isEqualTo(4);
        assertThat(request.getValue().firstWeek()).isTrue();
        assertThat(request.getValue().healthGoal()).isEqualTo(HealthGoal.LOSE);
        verify(meals).dailyNutritionTotals(MEMBER, onboarded, WEEK.plusDays(6));
    }

    // T8
    @Test
    void 기간_안_기록이_없으면_AI를_부르지_않고_정해_둔_문구로_저장한다() {
        givenPlanStartedOn(LocalDate.of(2026, 10, 1));
        givenMeals(WEEK, 7, 0);

        service.createLastWeek();

        WeeklyReport saved = saved();
        assertThat(saved.getContent().comment().source()).isEqualTo(CommentSource.FIXED);
        assertThat(saved.getContent().comment().text())
                .isEqualTo(WeeklyReportService.NO_RECORD_COMMENT);
        assertThat(saved.getContent().diet().level()).isEqualTo(DietLevel.NO_RECORD);
        verify(commentWriter, never()).write(any());
    }

    // T9
    @Test
    void AI가_실패하면_정해_둔_문구로_저장하고_다음_회원도_처리한다() {
        long other = 8L;
        given(plans.findMemberIdsStartedOnOrBefore(WEEK.plusDays(6)))
                .willReturn(List.of(MEMBER, other));
        givenPlanStartedOn(LocalDate.of(2026, 10, 1));
        given(plans.findByMemberIdOrderByStartedOnAscIdAsc(other))
                .willReturn(List.of(plan(other, LocalDate.of(2026, 10, 1))));
        givenMeals(WEEK, 7, 1);
        given(meals.dailyNutritionTotals(eq(other), any(), any())).willReturn(views(WEEK, 7, 1));
        given(commentWriter.write(any()))
                .willThrow(new WeeklyReportCommentWriter.CommentFailure("HTTP 502"));

        assertThat(service.createLastWeek()).isEqualTo(2);

        ArgumentCaptor<WeeklyReport> captor = ArgumentCaptor.forClass(WeeklyReport.class);
        verify(writer, times(2)).write(captor.capture());
        assertThat(captor.getAllValues())
                .allSatisfy(
                        report -> {
                            assertThat(report.getContent().comment().source())
                                    .isEqualTo(CommentSource.FIXED);
                            assertThat(report.getContent().comment().text())
                                    .isEqualTo(WeeklyReportService.FIXED_COMMENT);
                        });
    }

    // T10
    @Test
    void 이미_리포트가_있으면_건너뛰고_AI를_부르지_않는다() {
        givenPlanStartedOn(LocalDate.of(2026, 10, 1));
        given(reports.existsByMemberIdAndWeekStartDate(MEMBER, WEEK)).willReturn(true);

        assertThat(service.createLastWeek()).isZero();

        verify(writer, never()).write(any());
        verify(commentWriter, never()).write(any());
    }

    // T11
    @Test
    void 일요일까지_온보딩하지_않은_회원은_대상이_아니다() {
        given(plans.findMemberIdsStartedOnOrBefore(WEEK.plusDays(6))).willReturn(List.of());

        assertThat(service.createLastWeek()).isZero();

        verify(plans).findMemberIdsStartedOnOrBefore(LocalDate.of(2026, 11, 15));
        verify(writer, never()).write(any());
    }

    // T11 대상 조회와 다른 경로로 들어와도, 첫 계획이 그 주 뒤면 만들지 않는다
    @Test
    void 첫_계획이_그_주_뒤면_만들지_않는다() {
        givenPlanStartedOn(LocalDate.of(2026, 11, 16));

        assertThat(service.create(MEMBER, WEEK)).isFalse();

        verify(writer, never()).write(any());
    }

    // 리뷰 V3: 저장이 유일 키에 걸리면 이미 있는 것으로 보고 예외 없이 거짓이다
    @Test
    void 저장이_유일_키에_걸리면_건너뛰고_예외가_나가지_않는다() {
        givenPlanStartedOn(LocalDate.of(2026, 10, 1));
        givenMeals(WEEK, 7, 0);
        given(writer.write(any()))
                .willThrow(
                        new DataIntegrityViolationException(
                                "uk_weekly_report_member_id_week_start_date"));

        assertThat(service.create(MEMBER, WEEK)).isFalse();
        assertThat(service.createLastWeek()).isZero();
    }

    // 리뷰 V3: 한 회원이 실패해도 다음 회원은 만든다
    @Test
    void 한_회원이_실패해도_다음_회원을_처리한다() {
        long other = 8L;
        given(plans.findMemberIdsStartedOnOrBefore(WEEK.plusDays(6)))
                .willReturn(List.of(MEMBER, other));
        givenPlanStartedOn(LocalDate.of(2026, 10, 1));
        given(plans.findByMemberIdOrderByStartedOnAscIdAsc(other))
                .willReturn(List.of(plan(other, LocalDate.of(2026, 10, 1))));
        given(meals.dailyNutritionTotals(eq(MEMBER), any(), any()))
                .willThrow(new IllegalStateException("meal down"));
        given(meals.dailyNutritionTotals(eq(other), any(), any())).willReturn(views(WEEK, 7, 0));

        assertThat(service.createLastWeek()).isEqualTo(1);

        WeeklyReport saved = saved();
        assertThat(saved.getMemberId()).isEqualTo(other);
    }

    // T8 (S15P31E101-791)
    @Test
    void skipsSyntheticMemberWithMealRecords() {
        givenPlanStartedOn(WEEK);
        givenMeals(WEEK, 7, 1);
        given(syntheticMembers.isSynthetic(MEMBER)).willReturn(true);

        assertThat(service.createFor(WEEK)).isZero();

        verify(plans, never()).findByMemberIdOrderByStartedOnAscIdAsc(MEMBER);
        verifyNoInteractions(meals, dailyGoals, weights, judgments, writer, commentWriter);
    }

    // T9 (S15P31E101-791)
    @Test
    void createsOnlyRegularMemberReport() {
        long synthetic = 8L;
        given(plans.findMemberIdsStartedOnOrBefore(WEEK.plusDays(6)))
                .willReturn(List.of(synthetic, MEMBER));
        given(plans.findByMemberIdOrderByStartedOnAscIdAsc(synthetic))
                .willReturn(List.of(plan(synthetic, WEEK)));
        given(syntheticMembers.isSynthetic(synthetic)).willReturn(true);
        givenPlanStartedOn(WEEK);

        assertThat(service.createFor(WEEK)).isEqualTo(1);
        assertThat(saved().getMemberId()).isEqualTo(MEMBER);
    }

    // T10 (S15P31E101-791)
    @Test
    void excludesSyntheticMemberFromTargets() {
        givenPlanStartedOn(WEEK);
        given(syntheticMembers.isSynthetic(MEMBER)).willReturn(true);

        assertThat(service.isTarget(MEMBER, WEEK)).isFalse();
        verify(plans, never()).findByMemberIdOrderByStartedOnAscIdAsc(MEMBER);
    }

    private void givenPlanStartedOn(LocalDate startedOn) {
        given(plans.findByMemberIdOrderByStartedOnAscIdAsc(MEMBER))
                .willReturn(List.of(plan(MEMBER, startedOn)));
    }

    private static CoachingPlan plan(long memberId, LocalDate startedOn) {
        return CoachingPlan.byFormula(memberId, INPUT, new TargetCalculator(), startedOn);
    }

    private void givenMeals(LocalDate from, int days, int mealCountPerDay) {
        given(meals.dailyNutritionTotals(eq(MEMBER), any(), any()))
                .willReturn(views(from, days, mealCountPerDay));
    }

    private static List<DailyNutritionView> views(LocalDate from, int days, int mealCount) {
        List<DailyNutritionView> views = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            views.add(
                    new DailyNutritionView(
                            from.plusDays(i),
                            mealCount,
                            mealCount == 0 ? 0 : 1500,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO,
                            BigDecimal.ZERO));
        }
        return views;
    }

    private WeeklyReport saved() {
        ArgumentCaptor<WeeklyReport> captor = ArgumentCaptor.forClass(WeeklyReport.class);
        verify(writer).write(captor.capture());
        return captor.getValue();
    }
}
