package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.*;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-671 T4~T10. 실제 H2 저장 트랜잭션으로 17시 전 생성, 지우고 다시 만들기, 조건 미달 거절을 본다.
@SpringBootTest
class LastMealManualRunServiceTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 13);
    private static final long MEMBER = 1L;
    @Autowired LastMealManualRunService service;
    @Autowired LastMealRecommendationRepository recommendations;
    @Autowired LastMealRecommendationItemRepository comboItems;
    @Autowired LastMealRefreshPageRepository pages;
    @Autowired DailyGoalRepository goals;
    @MockitoBean CoachingPlanRepository plans;
    @MockitoBean DailyGoalService dailyGoals;
    @MockitoBean MealQueryService meals;
    @MockitoBean FoodNutritionQueryService foods;
    @MockitoBean LastMealSuggester suggester;
    @MockitoBean LastMealNotifier notifier;
    @MockitoBean CoachingToday today;
    @MockitoBean LastMealProperties properties;

    @BeforeEach
    void setup() {
        pages.deleteAll();
        comboItems.deleteAll();
        recommendations.deleteAll();
        goals.deleteAll();
        at("14:00");
        when(properties.startTime()).thenReturn(LocalTime.of(17, 0));
        when(properties.retryInterval()).thenReturn(Duration.ofMinutes(10));
        when(properties.maxAttempts()).thenReturn(4);
        when(properties.candidateLimit()).thenReturn(30);
        when(properties.maxRemainingKcal()).thenReturn(1000);
        when(properties.maxRefreshes()).thenReturn(2);
        when(properties.refreshTimeout()).thenReturn(Duration.ofMinutes(2));
        CoachingPlan plan = mock(CoachingPlan.class);
        when(plan.getMemberId()).thenReturn(MEMBER);
        when(plan.isOpenOn(DATE)).thenReturn(true);
        when(plan.getTargetKcal()).thenReturn(new BigDecimal("2000"));
        when(plan.getCarbRatio()).thenReturn(new BigDecimal("40"));
        when(plan.getProteinRatio()).thenReturn(new BigDecimal("30"));
        when(plan.getFatRatio()).thenReturn(new BigDecimal("30"));
        when(plan.getCalcInput())
                .thenReturn(
                        new PlanInput(
                                Gender.MALE,
                                LocalDate.of(1995, 1, 1),
                                new BigDecimal("170"),
                                new BigDecimal("70"),
                                HealthGoal.MAINTAIN,
                                ActivityLevel.values()[0]));
        when(plans.findByMemberIdAndEndedOnIsNull(MEMBER)).thenReturn(Optional.of(plan));
        DailyGoal goal = goals.saveAndFlush(DailyGoal.of(plan, DATE, DATE));
        when(dailyGoals.find(MEMBER, DATE)).thenReturn(Optional.of(goal));
        intake(1600, 1);
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(
                        List.of(
                                new LastMealFoodView(
                                        10L,
                                        "D101-004160000-0001",
                                        "추천 음식",
                                        new BigDecimal("200"),
                                        new BigDecimal("200"),
                                        new BigDecimal("150"),
                                        new BigDecimal("70"),
                                        100,
                                        true)));
        when(suggester.suggest(any())).thenReturn(new LastMealSuggester.Suggested("1", "test"));
    }

    private void at(String time) {
        CoachingToday fixed =
                new CoachingToday(
                        Clock.fixed(
                                DATE.atTime(LocalTime.parse(time))
                                        .atZone(ZoneId.of("Asia/Seoul"))
                                        .toInstant(),
                                ZoneOffset.UTC));
        when(today.now()).thenReturn(fixed.now());
        when(today.get()).thenReturn(fixed.get());
    }

    private void intake(int kcal, int mealCount) {
        when(meals.dailyNutritionTotals(MEMBER, DATE, DATE))
                .thenReturn(
                        List.of(
                                new DailyNutritionView(
                                        DATE,
                                        mealCount,
                                        kcal,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));
    }

    private LastMealRecommendation saved() {
        return recommendations.findByMemberIdAndRecommendationDate(MEMBER, DATE).orElseThrow();
    }

    private void expectConflict() {
        assertThatThrownBy(() -> service.run(MEMBER))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.CONFLICT);
    }

    // T4
    @Test
    void 기준_시각_전에도_오늘_추천을_만들고_알린다() {
        var result = service.run(MEMBER);

        assertThat(result)
                .isEqualTo(
                        new LastMealManualRunService.Result(
                                MEMBER, DATE, LastMealRecommendationStatus.RECOMMENDED, true));
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(saved().getNotifiedAt()).isEqualTo(DATE.atTime(14, 0));
        verify(notifier, times(1)).notifyRecommendation(MEMBER, DATE, "추천 음식", false);
    }

    // T5
    @Test
    void 오늘_추천이_있으면_항목과_다시_추천_장까지_지우고_다시_만든다() {
        service.run(MEMBER);
        LastMealRecommendation first = saved();
        pages.saveAndFlush(
                new LastMealRefreshPage(first.getId(), 1, first.getBasis(), first.getItem()));
        assertThat(comboItems.findByRecommendationIdOrderByRefreshNoAscSeqAsc(first.getId()))
                .isNotEmpty();

        at("14:05");
        var result = service.run(MEMBER);

        assertThat(recommendations.count()).isEqualTo(1);
        assertThat(saved().getId()).isNotEqualTo(first.getId());
        assertThat(saved().getNotifiedAt()).isEqualTo(DATE.atTime(14, 5));
        assertThat(comboItems.findByRecommendationIdOrderByRefreshNoAscSeqAsc(first.getId()))
                .isEmpty();
        assertThat(pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(first.getId()))
                .isEmpty();
        assertThat(result.notified()).isTrue();
        verify(notifier, times(2)).notifyRecommendation(MEMBER, DATE, "추천 음식", false);
    }

    // T6
    @Test
    void 남은_열량_상한_초과는_409이고_기존_추천을_지우지_않는다() {
        service.run(MEMBER);
        long id = saved().getId();
        intake(999, 1);

        expectConflict();

        assertThat(saved().getId()).isEqualTo(id);
        verify(notifier, times(1)).notifyRecommendation(anyLong(), any(), any(), anyBoolean());
    }

    // T7 (가)
    @Test
    void 열린_계획이_없으면_409() {
        when(plans.findByMemberIdAndEndedOnIsNull(MEMBER)).thenReturn(Optional.empty());
        expectConflict();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    // T7 (나)
    @Test
    void 하루_목표가_없으면_409() {
        when(dailyGoals.find(MEMBER, DATE)).thenReturn(Optional.empty());
        expectConflict();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    // T7 (다)
    @Test
    void 오늘_식사가_없으면_409() {
        intake(0, 0);
        expectConflict();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    // T7 (라)
    @Test
    void 기준_시각_이후_식사가_있으면_409() {
        when(meals.hasMealEatenAtOrAfter(MEMBER, DATE.atTime(17, 0))).thenReturn(true);
        expectConflict();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    // T8
    @Test
    void 목표를_채웠으면_알림_없이_저장한다() {
        intake(1800, 2);
        var result = service.run(MEMBER);
        assertThat(result.status()).isEqualTo(LastMealRecommendationStatus.GOAL_MET);
        assertThat(result.notified()).isFalse();
        verifyNoInteractions(suggester, notifier);
    }

    // T9
    @Test
    void AI가_실패하면_재시도_대기로_저장하고_알리지_않는다() {
        when(suggester.suggest(any()))
                .thenReturn(new LastMealSuggester.Failed(LastMealSuggester.Failure.UNAVAILABLE));
        var result = service.run(MEMBER);
        assertThat(result.status()).isEqualTo(LastMealRecommendationStatus.RETRY_PENDING);
        assertThat(result.notified()).isFalse();
        verifyNoInteractions(notifier);
    }

    // T10
    @Test
    void 다시_추천이_진행_중이면_409이고_지우지_않는다() {
        service.run(MEMBER);
        LastMealRecommendation first = saved();
        first.requestRefresh(DATE.atTime(14, 0), 2, Duration.ofMinutes(2));
        recommendations.saveAndFlush(first);
        at("14:01");

        expectConflict();

        assertThat(saved().getId()).isEqualTo(first.getId());
    }

    // 리뷰 U1: 지운 뒤 생성 단계에서 예외가 나면 추천이 없는 채로 남고, 같은 요청을 다시 부르면 복구된다
    @Test
    void 지운_뒤_생성이_실패하면_추천이_없고_다시_부르면_복구된다() {
        service.run(MEMBER);
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenThrow(new IllegalStateException("음식 조회 실패"));

        assertThatThrownBy(() -> service.run(MEMBER)).isInstanceOf(IllegalStateException.class);
        assertThat(recommendations.findByMemberIdAndRecommendationDate(MEMBER, DATE)).isEmpty();

        reset(foods);
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(
                        List.of(
                                new LastMealFoodView(
                                        10L,
                                        "D101-004160000-0001",
                                        "추천 음식",
                                        new BigDecimal("200"),
                                        new BigDecimal("200"),
                                        new BigDecimal("150"),
                                        new BigDecimal("70"),
                                        100,
                                        true)));
        assertThat(service.run(MEMBER).status())
                .isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
    }

    // 리뷰 U1: 조건 확인과 생성 사이에 식사 기록이 바뀌면 409이고, 이미 지운 추천은 남지 않는다
    @Test
    void 지운_뒤_조건이_바뀌면_409이고_추천이_없다() {
        service.run(MEMBER);
        when(meals.dailyNutritionTotals(MEMBER, DATE, DATE))
                .thenReturn(
                        List.of(
                                new DailyNutritionView(
                                        DATE,
                                        1,
                                        1600,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)),
                        List.of(
                                new DailyNutritionView(
                                        DATE,
                                        1,
                                        999,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));

        expectConflict();

        assertThat(recommendations.findByMemberIdAndRecommendationDate(MEMBER, DATE)).isEmpty();
    }
}
