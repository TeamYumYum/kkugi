package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.atLeastOnce;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.*;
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
    @Autowired LastMealRecommendationItemRepository comboItems;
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
        comboItems.deleteAll();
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
        when(plans.findMemberIdsWithoutLastMeal(DATE)).thenReturn(List.of(1L));
        when(plans.findByMemberIdInAndEndedOnIsNullOrderByMemberId(anyCollection()))
                .thenReturn(List.of(plan));
        when(plans.findByMemberIdAndEndedOnIsNull(1L)).thenReturn(Optional.of(plan));
        DailyGoal goal = goals.saveAndFlush(DailyGoal.of(plan, DATE, DATE));
        when(dailyGoals.find(1L, DATE)).thenReturn(Optional.of(goal));
        intake(1600);
        var food =
                new LastMealFoodView(
                        10L,
                        "D101-004160000-0001",
                        "추천 음식",
                        new BigDecimal("200"),
                        new BigDecimal("200"),
                        new BigDecimal("150"),
                        new BigDecimal("70"),
                        100,
                        true);
        when(foods.findActiveFoodsBySourceIds(anyCollection())).thenReturn(List.of(food));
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
        dayIntake(new MemberDailyIntakeView(1L, kcal, DATE.atTime(8, 0)));
    }

    /** 배치가 대상을 고를 때 읽는 묶음 조회. 비우면 오늘 식사가 없는 회원이다. */
    private void dayIntake(MemberDailyIntakeView... intakes) {
        when(meals.dailyIntakes(anyCollection(), eq(DATE))).thenReturn(List.of(intakes));
    }

    private void success(int grams) {
        when(suggester.suggest(any()))
                .thenAnswer(
                        invocation -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            return new LastMealSuggester.Suggested("1", "test");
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
        dayIntake(new MemberDailyIntakeView(1L, 1600, DATE.atTime(17, 0)));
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
        dayIntake();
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
        dayIntake();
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
        verify(notifier, times(1)).notifyRecommendation(1L, DATE, "추천 음식", false);
        verify(suggester, times(1)).suggest(any());
    }

    @Test
    void eveningMealAlreadyEaten_skipsWithoutCallingAi() {
        eveningMeal();
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester);
    }

    /** 대상을 고른 뒤 처리하기 전에 저녁을 기록하면 묶음 조회 결과가 아니라 지금 기록을 따른다. */
    @Test
    void eveningMealRecordedAfterSelection_isRechecked() {
        when(meals.hasMealEatenAtOrAfter(1L, DATE.atTime(17, 0))).thenReturn(true);
        batch.run();
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester);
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
    void serverKeepsBrandedServing() {
        batch.run();
        assertThat(saved().getItem().getGrams()).isEqualTo(100);
        assertThat(saved().getItem().kcal()).isEqualTo(200);
        verify(foods).findActiveFoodsBySourceIds(anyCollection());
    }

    @Test
    void allMacrosDeficient_passesFocusToOptionSelector() {
        batch.run();
        verify(suggester).suggest(argThat(r -> r.deficientNutrients().size() == 3));
    }

    @Test
    void someMacrosDeficient_passesOnlyDeficientFocus() {
        intake(1600, new BigDecimal("1000"), BigDecimal.ZERO, new BigDecimal("1000"));
        batch.run();
        verify(suggester)
                .suggest(
                        argThat(r -> r.deficientNutrients().equals(Set.of(LastMealMacro.PROTEIN))));
    }

    @Test
    void rejectsFoodOutsideCandidates() {
        when(suggester.suggest(any())).thenReturn(new LastMealSuggester.Suggested("99", "test"));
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
        assertThat(requests.getAllValues().get(1).options())
                .isEqualTo(requests.getAllValues().getFirst().options());
        verify(meals, times(1)).dailyNutritionTotals(1L, DATE, DATE);
        verify(notifier, times(1)).notifyRecommendation(1L, DATE, "추천 음식", false);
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
        // S15P31E101-510: 저녁을 이미 먹었으면 카드가 숨겨지므로 추천도 만들지 않는다
        assertThat(recommendations.count()).isZero();
        verifyNoInteractions(suggester, notifier);
    }

    @Test
    void catchUpAfterRestart() {
        at("19:00");
        batch.run();
        assertThat(saved().getStatus()).isEqualTo(LastMealRecommendationStatus.RECOMMENDED);
    }

    @Test
    void noPlan_skipped() {
        when(plans.findMemberIdsWithoutLastMeal(DATE)).thenReturn(List.of());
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
        when(plans.findMemberIdsWithoutLastMeal(DATE)).thenReturn(List.of());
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

    @Test
    void largeMealUsesRoleCandidatesWithoutDensityFilter() {
        // 조합 계산은 역할 표의 후보만 쓰고, 이전의 열량 밀도 후보 조회는 부르지 않는다(리뷰 U8)
        when(properties.maxRemainingKcal()).thenReturn(5000);
        when(plan.getTargetKcal()).thenReturn(BigDecimal.valueOf(3000));
        var goal = goals.findByMemberIdAndGoalDate(1L, DATE).orElseThrow();
        goal.retarget(plan);
        goals.saveAndFlush(goal);
        when(dailyGoals.find(1L, DATE)).thenReturn(Optional.of(goal));
        intake(400);
        batch.run();
        verify(foods).findActiveFoodsBySourceIds(anyCollection());
        verify(foods, org.mockito.Mockito.never())
                .recommendationCandidates(
                        any(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt());
        verify(foods, org.mockito.Mockito.never())
                .balancedCandidates(
                        any(),
                        any(),
                        any(),
                        org.mockito.ArgumentMatchers.anyInt(),
                        org.mockito.ArgumentMatchers.anyInt());
    }

    @Test
    void failureLogsStackTrace(org.springframework.boot.test.system.CapturedOutput output) {
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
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
        verify(meals, atLeastOnce()).hasMealEatenAtOrAfter(1L, DATE.atTime(10, 0));
    }
}
