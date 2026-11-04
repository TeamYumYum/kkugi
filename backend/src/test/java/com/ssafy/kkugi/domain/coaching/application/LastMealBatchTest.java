package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.never;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.*;
import com.ssafy.kkugi.domain.meal.application.Macro;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

// S15P31E101-476 T1-T12: 실제 H2 저장 트랜잭션과 도메인 상태 전이.
@SpringBootTest
@org.junit.jupiter.api.extension.ExtendWith(
        org.springframework.boot.test.system.OutputCaptureExtension.class)
class LastMealBatchTest {
    private static final LocalDate DATE = LocalDate.of(2026, 11, 3);
    @Autowired LastMealBatch batch;
    @Autowired LastMealWriter writer;
    @Autowired LastMealRecommendationRepository recommendations;
    @Autowired DailyGoalRepository goals;
    @MockitoBean CoachingPlanRepository plans;
    @MockitoBean DailyGoalService dailyGoals;
    @MockitoBean MealQueryService meals;
    @MockitoBean FoodNutritionQueryService foods;
    @MockitoBean LastMealSuggester suggester;
    @MockitoBean LastMealNotifier notifier;
    @MockitoBean CoachingToday today;
    @MockitoBean LastMealProperties properties;
    private CoachingPlan plan;

    @BeforeEach
    void setup() {
        recommendations.deleteAll();
        goals.deleteAll();
        at("17:00");
        when(properties.startTime()).thenReturn(LocalTime.of(17, 0));
        when(properties.retryInterval()).thenReturn(Duration.ofMinutes(10));
        when(properties.maxAttempts()).thenReturn(4);
        when(properties.candidateLimit()).thenReturn(30);
        when(properties.maxRemainingKcal()).thenReturn(1000);
        plan = mock(CoachingPlan.class);
        when(plan.getMemberId()).thenReturn(1L);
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
        when(plans.findByEndedOnIsNull()).thenReturn(List.of(plan));
        when(plans.findByMemberIdAndEndedOnIsNull(1L)).thenReturn(Optional.of(plan));
        DailyGoal goal = goals.saveAndFlush(DailyGoal.of(plan, DATE, DATE));
        when(dailyGoals.find(1L, DATE)).thenReturn(Optional.of(goal));
        intake(1600);
        var food =
                new FoodNutritionView(
                        10L,
                        "추천 음식",
                        new BigDecimal("200"),
                        new BigDecimal("20"),
                        new BigDecimal("10"),
                        new BigDecimal("5"),
                        100);
        when(foods.recommendationCandidates(anySet(), eq(30), anyInt())).thenReturn(List.of(food));
        when(foods.balancedCandidates(any(), any(), any(), eq(30), anyInt()))
                .thenReturn(List.of(food));
        when(foods.findActiveFoods(List.of(10L))).thenReturn(List.of(food));
        success(100);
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

    private void intake(int kcal) {
        intake(kcal, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private void intake(int kcal, BigDecimal carb, BigDecimal protein, BigDecimal fat) {
        when(meals.dailyNutritionTotals(1L, DATE, DATE))
                .thenReturn(List.of(new DailyNutritionView(DATE, 1, kcal, carb, protein, fat)));
    }

    private void success(int grams) {
        when(suggester.suggest(any()))
                .thenAnswer(
                        invocation -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            return new LastMealSuggester.Suggested(
                                    10L, grams, "영양을 채워 봐요.", "test");
                        });
    }

    private void failure() {
        when(suggester.suggest(any()))
                .thenReturn(new LastMealSuggester.Failed(LastMealSuggester.Failure.UNAVAILABLE));
    }

    private LastMealRecommendation saved() {
        return recommendations.findByMemberIdAndRecommendationDate(1L, DATE).orElseThrow();
    }

    private void eveningMeal() {
        when(meals.hasMealEatenAtOrAfter(1L, DATE.atTime(17, 0))).thenReturn(true);
    }

    @Test
    void noMealsToday_skipsWithoutRow() {
        when(meals.dailyNutritionTotals(1L, DATE, DATE))
                .thenReturn(
                        List.of(
                                new DailyNutritionView(
                                        DATE,
                                        0,
                                        0,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier, foods);
    }

    @Test
    void firstMealLater_createsNextMinute() {
        when(meals.dailyNutritionTotals(1L, DATE, DATE))
                .thenReturn(
                        List.of(
                                new DailyNutritionView(
                                        DATE,
                                        0,
                                        0,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester);
        intake(1600);
        at("17:01");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(recommendations.count()).isEqualTo(1);
        verify(suggester).suggest(any());
    }

    @Test
    void beforeStartTime_doesNothing() {
        at("16:59");
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    @Test
    void goalMet_savesWithoutNotify() {
        intake(1800);
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.GOAL_MET);
        verifyNoInteractions(suggester, notifier);
    }

    @Test
    void recommends_andNotifiesOnce() {
        batch.run();
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(recommendations.count()).isEqualTo(1);
        assertThat(saved().getNotifiedAt()).isEqualTo(DATE.atTime(17, 0));
        verify(notifier, times(1)).notifyRecommendation(1L, DATE, "추천 음식");
        verify(suggester, times(1)).suggest(any());
    }

    @Test
    void retrySuccessAfterLunchRecorded_doesNotNotify() {
        failure();
        batch.run();
        // 재시도 대기 중에 점심을 몰아 기록하면 카드는 숨겨지므로 알림도 보내지 않는다
        when(meals.hasMealRecordedSince(eq(1L), eq(DATE), any())).thenReturn(true);
        at("17:10");
        success(100);
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(saved().getNotifiedAt()).isNull();
        verifyNoInteractions(notifier);
    }

    @Test
    void remainingOverLimit_skipsWithoutRow() {
        intake(999);
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester);
    }

    @Test
    void remainingAtLimit_recommends() {
        intake(1000);
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
    }

    @Test
    void adjustsGrams() {
        success(400);
        batch.run();
        assertThat(saved().getItem().getGrams()).isEqualTo(300);
        assertThat(saved().getItem().kcal()).isEqualTo(600);
        verify(foods).balancedCandidates(any(), any(), any(), eq(30), eq(50));
    }

    @Test
    void allMacrosDeficient_usesTargetRatioCandidates() {
        batch.run();
        verify(foods)
                .balancedCandidates(
                        argThat(v -> v.compareTo(new BigDecimal("40")) == 0),
                        argThat(v -> v.compareTo(new BigDecimal("30")) == 0),
                        argThat(v -> v.compareTo(new BigDecimal("30")) == 0),
                        eq(30),
                        eq(50));
        verify(foods, never()).recommendationCandidates(anySet(), anyInt(), anyInt());
    }

    @Test
    void someMacrosDeficient_usesFocusedCandidates() {
        intake(1600, new BigDecimal("1000"), BigDecimal.ZERO, new BigDecimal("1000"));
        batch.run();
        verify(foods).recommendationCandidates(eq(Set.of(Macro.PROTEIN)), eq(30), eq(50));
        verify(foods, never()).balancedCandidates(any(), any(), any(), anyInt(), anyInt());
    }

    @Test
    void rejectsFoodOutsideCandidates() {
        when(suggester.suggest(any()))
                .thenReturn(new LastMealSuggester.Suggested(99, 100, "이유", "test"));
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RETRY_PENDING);
        assertThat(saved().getNextAttemptAt()).isEqualTo(DATE.atTime(17, 10));
        verifyNoInteractions(notifier);
    }

    @Test
    void retryThenSuccess() {
        failure();
        batch.run();
        at("17:09");
        batch.run();
        verify(suggester, times(1)).suggest(any());
        intake(1999);
        at("17:10");
        success(100);
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(saved().getAttemptCount()).isEqualTo(2);
        assertThat(saved().getBasis().getIntakeKcal()).isEqualTo(1600);
        var requests = org.mockito.ArgumentCaptor.forClass(LastMealSuggester.Request.class);
        verify(suggester, times(2)).suggest(requests.capture());
        var firstRange = requests.getAllValues().getFirst().kcalRange();
        var retryRange = requests.getAllValues().get(1).kcalRange();
        assertThat(retryRange.lower()).isEqualByComparingTo(firstRange.lower());
        assertThat(retryRange.upper()).isEqualByComparingTo(firstRange.upper());
        verify(meals, times(1)).dailyNutritionTotals(1L, DATE, DATE);
        verify(notifier, times(1)).notifyRecommendation(1L, DATE, "추천 음식");
    }

    @Test
    void retryExhausted() {
        failure();
        for (String time : List.of("17:00", "17:10", "17:20", "17:30")) {
            at(time);
            batch.run();
        }
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        assertThat(saved().getAttemptCount()).isEqualTo(4);
        assertThat(saved().getNextAttemptAt()).isNull();
        verify(suggester, times(4)).suggest(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void retryAbandonedAfterEveningMeal() {
        failure();
        batch.run();
        eveningMeal();
        at("17:10");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        verify(suggester, times(1)).suggest(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void noNotifyWhenEveningMealExists() {
        at("18:00");
        eveningMeal();
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        assertThat(saved().getNotifiedAt()).isNull();
        verifyNoInteractions(notifier);
    }

    @Test
    void catchUpAfterRestart() {
        at("19:00");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
    }

    @Test
    void noPlan_skipped() {
        when(plans.findByEndedOnIsNull()).thenReturn(List.of());
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    @Test
    void nextAttemptUsesStartTimeEvenWhenAiTakesOneMinute() {
        doAnswer(
                        call -> {
                            at("17:01");
                            return new LastMealSuggester.Failed(
                                    LastMealSuggester.Failure.UNAVAILABLE);
                        })
                .when(suggester)
                .suggest(any());
        batch.run();
        assertThat(saved().getNextAttemptAt()).isEqualTo(DATE.atTime(17, 10));
        at("17:10");
        doAnswer(
                        call -> {
                            at("17:11");
                            return new LastMealSuggester.Failed(
                                    LastMealSuggester.Failure.UNAVAILABLE);
                        })
                .when(suggester)
                .suggest(any());
        batch.run();
        assertThat(saved().getNextAttemptAt()).isEqualTo(DATE.atTime(17, 20));
        assertThat(saved().getAttemptCount()).isEqualTo(2);
    }

    @Test
    void previousDayRetryIsAbandonedEvenBeforeStartTime() {
        failure();
        batch.run();
        when(today.get()).thenReturn(DATE.plusDays(1));
        when(today.now()).thenReturn(DATE.plusDays(1).atTime(0, 5).atOffset(ZoneOffset.ofHours(9)));
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        assertThat(saved().getNextAttemptAt()).isNull();
        verify(suggester, times(1)).suggest(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void retryWithoutOpenPlanIsAbandoned() {
        failure();
        batch.run();
        when(plans.findByEndedOnIsNull()).thenReturn(List.of());
        when(plans.findByMemberIdAndEndedOnIsNull(1L)).thenReturn(Optional.empty());
        at("17:10");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        assertThat(saved().getNextAttemptAt()).isNull();
        verify(suggester, times(1)).suggest(any());
        verifyNoInteractions(notifier);
    }

    @Test
    void finishRetryDiscardsResponseAfterAttemptCountChanges() {
        failure();
        batch.run();
        at("17:10");
        var stale = writer.prepareRetry(1L, DATE).orElseThrow();
        writer.finishRetry(stale, null);
        assertThat(saved().getAttemptCount()).isEqualTo(2);
        at("17:20");
        var item =
                new LastMealItem(
                        10L,
                        "늦은 음식",
                        100,
                        new BigDecimal("200"),
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        BigDecimal.ZERO,
                        "늦은 응답");
        writer.finishRetry(stale, item);
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RETRY_PENDING);
        assertThat(saved().getAttemptCount()).isEqualTo(2);
        assertThat(saved().getNextAttemptAt()).isEqualTo(DATE.atTime(17, 20));
        assertThat(saved().getItem()).isNull();
        verifyNoInteractions(notifier);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({"3000,115", "3001,116"})
    void largeMealRaisesCandidateMinimumDensity(int targetKcal, int expectedMinimum) {
        // 최소 열량 밀도 계산만 본다. 남은 열량 상한은 넉넉히 둔다
        when(properties.maxRemainingKcal()).thenReturn(5000);
        when(plan.getTargetKcal()).thenReturn(BigDecimal.valueOf(targetKcal));
        var goal = goals.findByMemberIdAndGoalDate(1L, DATE).orElseThrow();
        goal.retarget(plan);
        goals.saveAndFlush(goal);
        when(dailyGoals.find(1L, DATE)).thenReturn(Optional.of(goal));
        intake(400);
        batch.run();
        verify(foods).balancedCandidates(any(), any(), any(), eq(30), eq(expectedMinimum));
    }

    @Test
    void failureLogsStackTrace(org.springframework.boot.test.system.CapturedOutput output) {
        when(foods.balancedCandidates(any(), any(), any(), eq(30), anyInt()))
                .thenThrow(new IllegalStateException("batch test failure"));
        batch.run();
        assertThat(output)
                .contains("IllegalStateException", "batch test failure", "failureLogsStackTrace");
    }

    @Test
    void startTimeIsConfigurable() {
        when(properties.startTime()).thenReturn(LocalTime.of(10, 0));
        at("10:00");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
        verify(meals).hasMealEatenAtOrAfter(1L, DATE.atTime(10, 0));
    }
}
