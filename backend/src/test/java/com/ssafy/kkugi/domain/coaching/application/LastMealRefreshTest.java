package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.*;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.error.*;
import com.ssafy.kkugi.global.properties.LastMealConfig;
import com.ssafy.kkugi.global.security.*;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.*;

/** 비동기 다시 추천의 접수, 저장, 만료와 조회를 검증한다(S15P31E101-513). */
@SpringBootTest
@AutoConfigureMockMvc
class LastMealRefreshTest {
    static final long MEMBER = 513001L;
    static final LocalDate DAY = LocalDate.of(2026, 11, 4);
    static final String PATH = "/api/v1/last-meal-recommendations/";
    @Autowired LastMealRefreshService service;
    @MockitoSpyBean LastMealRefreshWriter writer;
    @Autowired LastMealRefreshWorker worker;
    @Autowired LastMealRecommendationQueryService queries;
    @Autowired LastMealRecommendationRepository recommendations;
    @Autowired LastMealRefreshPageRepository pages;
    @Autowired DailyGoalRepository goals;
    @Autowired CoachingMemberEraser eraser;
    @Autowired LastMealBatch batch;
    @Autowired LastMealRecommendationItemRepository comboItems;
    @Autowired LastMealComboStore comboStore;
    @Autowired MockMvc mvc;
    @Autowired JwtTokenService tokens;
    @Autowired org.springframework.transaction.PlatformTransactionManager transactions;
    @MockitoBean CoachingToday today;
    @MockitoBean CoachingPlanRepository plans;
    @MockitoBean MealQueryService meals;
    @MockitoBean FoodNutritionQueryService foods;
    @MockitoBean LastMealSuggester suggester;
    @MockitoBean LastMealNotifier notifier;
    @MockitoBean MemberOnboardingStatus onboarding;

    @MockitoBean(name = LastMealConfig.REFRESH_EXECUTOR)
    Executor executor;

    List<Runnable> tasks = new ArrayList<>();

    static BigDecimal n(int value) {
        return BigDecimal.valueOf(value);
    }

    static LastMealBasis basis(int kcal) {
        return new LastMealBasis(
                n(2000), new MacroRatio(n(40), n(30), n(30)), kcal, n(0), n(0), n(0));
    }

    static LastMealItem item(long id) {
        return new LastMealItem(
                id, "닭가슴살 볶음밥 " + id, 100, n(200), n(20), n(10), n(5), "부족한 영양소를 채우는 음식이에요.");
    }

    LastMealFoodView food(long id) {
        return new LastMealFoodView(
                id,
                switch ((int) id) {
                    case 10 -> "D101-004160000-0001";
                    case 20 -> "D101-004310000-0001";
                    default -> "D101-004500000-0001";
                },
                "닭가슴살 볶음밥 " + id,
                n(200),
                n(200),
                n(150),
                n(70),
                100,
                true);
    }

    void at(int minute) {
        when(today.now()).thenReturn(DAY.atTime(18, minute).atOffset(ZoneOffset.ofHours(9)));
        when(today.get()).thenReturn(DAY);
    }

    void intake(int kcal) {
        when(meals.dailyNutritionTotals(MEMBER, DAY, DAY))
                .thenReturn(List.of(new DailyNutritionView(DAY, 1, kcal, n(0), n(0), n(0))));
    }

    LastMealRecommendation saved() {
        return recommendations.findByMemberIdAndRecommendationDate(MEMBER, DAY).orElseThrow();
    }

    String token(long member) {
        return "Bearer "
                + tokens.createAccessToken(
                        new AuthenticatedMember(member, MemberRole.USER),
                        UUID.randomUUID().toString());
    }

    void complete() {
        tasks.removeFirst().run();
    }

    @BeforeEach
    void setup() {
        at(0);
        var plan = mock(CoachingPlan.class);
        when(plan.getMemberId()).thenReturn(MEMBER);
        when(plan.isOpenOn(DAY)).thenReturn(true);
        when(plan.getTargetKcal()).thenReturn(n(2000));
        when(plan.getCarbRatio()).thenReturn(n(40));
        when(plan.getProteinRatio()).thenReturn(n(30));
        when(plan.getFatRatio()).thenReturn(n(30));
        when(plan.getCalcInput())
                .thenReturn(
                        new PlanInput(
                                Gender.MALE,
                                LocalDate.of(1995, 1, 1),
                                n(170),
                                n(70),
                                HealthGoal.MAINTAIN,
                                ActivityLevel.values()[0]));
        when(plans.findByMemberIdAndEndedOnIsNull(MEMBER)).thenReturn(Optional.of(plan));
        goals.saveAndFlush(DailyGoal.of(plan, DAY, DAY));
        recommendations.saveAndFlush(
                LastMealRecommendation.recommended(MEMBER, DAY, basis(1600), item(10)));
        intake(1600);
        when(onboarding.isOnboarded(anyLong())).thenReturn(true);
        doAnswer(
                        inv -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            assertThat(saved().getRefreshRequestedAt()).isNotNull();
                            tasks.add(inv.getArgument(0));
                            return null;
                        })
                .when(executor)
                .execute(any());
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(List.of(food(10), food(20), food(30)));
        when(suggester.suggest(any()))
                .thenAnswer(
                        inv -> {
                            assertThat(
                                            TransactionSynchronizationManager
                                                    .isActualTransactionActive())
                                    .isFalse();
                            LastMealSuggester.Request req = inv.getArgument(0);
                            assertThat(req.options())
                                    .flatExtracting(LastMealSuggester.Option::foods)
                                    .extracting(LastMealSuggester.Food::name)
                                    .doesNotContain("닭가슴살 볶음밥 10");
                            return new LastMealSuggester.Suggested(
                                    req.options().getFirst().optionId(), "test");
                        });
    }

    @AfterEach
    void cleanup() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        s -> {
                            comboItems.deleteAllOfMember(MEMBER);
                            pages.deleteAllOfMember(MEMBER);
                            recommendations.deleteAllOfMember(MEMBER);
                            goals.deleteAllOfMember(MEMBER);
                        });
    }

    @Test
    void twoSuccessesThenThirdRejectedAndLegacyFieldsUnchanged() throws Exception {
        var accepted = service.refresh(MEMBER, DAY);
        assertThat(accepted.refreshing()).isTrue();
        assertThat(tasks).hasSize(1);
        complete();
        at(1);
        service.refresh(MEMBER, DAY);
        complete();
        var view = queries.get(MEMBER, DAY);
        assertThat(view.pages()).hasSize(3);
        assertThat(view.pages())
                .extracting(p -> p.item().getFoodId())
                .containsExactly(10L, 20L, 30L);
        assertThat(view.item().getFoodId()).isEqualTo(10L);
        assertThat(view.item().getReason()).isEqualTo(item(10).getReason());
        assertThat(view.basis().getIntakeKcal()).isEqualTo(1600);
        assertThat(view.refreshRemaining()).isZero();
        assertThat(view.refreshBlockedReason())
                .isEqualTo(LastMealRefreshBlockedReason.NO_REMAINING);
        assertThatThrownBy(() -> service.refresh(MEMBER, DAY))
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(ErrorCode.LAST_MEAL_REFRESH_UNAVAILABLE));
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));
        assertThat(tasks).isEmpty();
        verifyNoInteractions(notifier);
    }

    @Test
    void T10_excludesEveryFoodFromBatchCombo() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        tx ->
                                comboStore.save(
                                        saved().getId(),
                                        0,
                                        new LastMealCombo(
                                                List.of(item(10), item(20)), false, Map.of())));
        service.refresh(MEMBER, DAY);
        complete();
        assertThat(queries.get(MEMBER, DAY).pages().getLast().combo().foods())
                .extracting(LastMealItem::getFoodId)
                .containsExactly(30L);
    }

    @Test
    void processingTimeIntakeAndSeenFoods() {
        service.refresh(MEMBER, DAY);
        intake(1650);
        complete();
        var page =
                pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(saved().getId())
                        .getFirst();
        assertThat(page.getBasis().getIntakeKcal()).isEqualTo(1650);
        assertThat(page.getItem().getFoodId()).isEqualTo(20L);
        assertThat(saved().getRefreshCount()).isEqualTo(1);
        assertThat(saved().getRefreshRequestedAt()).isNull();
    }

    @Test
    void noCandidateConsumesOneWithoutAi() {
        when(foods.findActiveFoodsBySourceIds(anyCollection())).thenReturn(List.of(food(10)));
        service.refresh(MEMBER, DAY);
        complete();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.NO_CANDIDATE);
        assertThat(saved().getRefreshCount()).isEqualTo(1);
        verifyNoInteractions(suggester);
    }

    @Test
    void aiFailuresDoNotConsume() {
        var results =
                List.of(
                        new LastMealSuggester.Failed(LastMealSuggester.Failure.UNAVAILABLE),
                        new LastMealSuggester.Suggested("999", "test"));
        for (LastMealSuggester.Result result : results) {
            doReturn(result).when(suggester).suggest(any());
            service.refresh(MEMBER, DAY);
            complete();
            assertThat(saved().getRefreshCount()).isZero();
            assertThat(saved().getRefreshRequestedAt()).isNull();
            assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.AI_FAILED);
        }
        assertThat(pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(saved().getId()))
                .isEmpty();
    }

    @Test
    void goalMetAndOverLimitConsumeWithoutPage() {
        service.refresh(MEMBER, DAY);
        intake(1800);
        assertThat(queries.get(MEMBER, DAY).refreshBlockedReason())
                .isEqualTo(LastMealRefreshBlockedReason.GOAL_MET);
        complete();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.GOAL_MET);
        intake(1600);
        service.refresh(MEMBER, DAY);
        intake(999);
        assertThat(queries.get(MEMBER, DAY).refreshBlockedReason())
                .isEqualTo(LastMealRefreshBlockedReason.OVER_LIMIT);
        complete();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.OVER_LIMIT);
        assertThat(saved().getRefreshCount()).isEqualTo(2);
        assertThat(pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(saved().getId()))
                .isEmpty();
        verifyNoInteractions(suggester);
    }

    @Test
    void unavailableRequestsDoNotMutateOrSchedule() throws Exception {
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER + 1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));
        mvc.perform(
                        post(PATH + DAY.minusDays(1) + "/refresh")
                                .header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));
        mvc.perform(
                        post(PATH + DAY.plusDays(1) + "/refresh")
                                .header("Authorization", token(MEMBER)))
                .andExpect(status().isBadRequest());
        when(meals.hasMealEatenAtOrAfter(MEMBER, DAY.atTime(17, 0))).thenReturn(true);
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict());
        assertThat(saved().getRefreshRequestedAt()).isNull();
        assertThat(saved().getRefreshCount()).isZero();
        assertThat(tasks).isEmpty();
        mvc.perform(post(PATH + DAY + "/refresh")).andExpect(status().isUnauthorized());
    }

    @Test
    void cardMealAtElevenRejectsRefreshWithoutMutationOrTask() throws Exception {
        // 11시 카드 식사가 있고 17시 이후 식사는 없는 Meal 공개 조회 결과다.
        when(meals.hasLastMealCardMeal(MEMBER, DAY)).thenReturn(true);
        when(meals.hasMealEatenAtOrAfter(MEMBER, DAY.atTime(17, 0))).thenReturn(false);
        assertThat(queries.get(MEMBER, DAY).hidden()).isTrue();
        var before = saved();

        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));

        var after = saved();
        assertThat(after.getRefreshRequestedAt()).isEqualTo(before.getRefreshRequestedAt());
        assertThat(after.getRefreshCount()).isEqualTo(before.getRefreshCount());
        assertThat(after.getLastRefreshResult()).isEqualTo(before.getLastRefreshResult());
        assertThat(tasks).isEmpty();
        verifyNoInteractions(executor, suggester);
    }

    @Test
    void acceptedAndInProgressThenExpiredAndLateResultDiscarded() throws Exception {
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.data.refreshing").value(true));
        assertThat(tasks).hasSize(1);
        var old = saved().getRefreshRequestedAt();
        at(1);
        assertThat(queries.get(MEMBER, DAY).refreshing()).isTrue();
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_IN_PROGRESS"));
        at(3);
        assertThat(queries.get(MEMBER, DAY).refreshing()).isFalse();
        assertThat(queries.get(MEMBER, DAY).lastRefreshResult())
                .isEqualTo(LastMealRefreshResult.AI_FAILED);
        service.refresh(MEMBER, DAY);
        complete();
        assertThat(saved().getRefreshRequestedAt()).isNotEqualTo(old);
        assertThat(saved().getRefreshCount()).isZero();
        complete();
        assertThat(saved().getRefreshCount()).isEqualTo(1);
    }

    @Test
    void executorRejectionClearsProgressWithoutConsumption() {
        doThrow(new RejectedExecutionException()).when(executor).execute(any());
        var response = service.refresh(MEMBER, DAY);
        assertThat(response.refreshing()).isFalse();
        assertThat(response.lastRefreshResult()).isEqualTo(LastMealRefreshResult.AI_FAILED);
        assertThat(saved().getRefreshRequestedAt()).isNull();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.AI_FAILED);
        assertThat(saved().getRefreshCount()).isZero();
    }

    @Test
    void withdrawalDeletesPagesBeforeRecommendation() {
        service.refresh(MEMBER, DAY);
        complete();
        eraser.erase(MEMBER);
        assertThat(recommendations.findByMemberIdAndRecommendationDate(MEMBER, DAY)).isEmpty();
        assertThat(pages.findAll()).noneMatch(p -> p.getItem().getFoodId().equals(20L));
    }

    @Test
    void yesterdayHasPriorityOverNoRemaining() {
        service.refresh(MEMBER, DAY);
        complete();
        service.refresh(MEMBER, DAY);
        complete();
        assertThat(saved().getRefreshCount()).isEqualTo(2);
        when(today.now()).thenReturn(DAY.plusDays(1).atTime(18, 0).atOffset(ZoneOffset.ofHours(9)));
        assertThat(queries.get(MEMBER, DAY).refreshBlockedReason())
                .isEqualTo(LastMealRefreshBlockedReason.NOT_TODAY);
    }

    @Test
    void blockedIntakeRejectsWithoutMutationOrTask() throws Exception {
        for (int kcal : new int[] {1800, 999}) {
            intake(kcal);
            mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));
            assertThat(saved().getRefreshRequestedAt()).isNull();
            assertThat(saved().getRefreshCount()).isZero();
            assertThat(saved().getLastRefreshResult()).isNull();
        }
        assertThat(tasks).isEmpty();
        verifyNoInteractions(suggester);
    }

    @Test
    void sameMemberWithGoalButNoRecommendationIsUnavailable() throws Exception {
        new TransactionTemplate(transactions)
                .executeWithoutResult(s -> recommendations.deleteAllOfMember(MEMBER));
        assertThat(goals.findByMemberIdAndGoalDate(MEMBER, DAY)).isPresent();
        mvc.perform(post(PATH + DAY + "/refresh").header("Authorization", token(MEMBER)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("LAST_MEAL_REFRESH_UNAVAILABLE"));
        assertThat(tasks).isEmpty();
        verifyNoInteractions(suggester);
    }

    @Test
    void expiredQueuedRequestSkipsAiWithoutNewRequest() {
        service.refresh(MEMBER, DAY);
        at(3);
        complete();
        assertFailedWithoutConsumption();
        verifyNoInteractions(suggester);
    }

    @Test
    void expiresDuringAiDiscardsResultWithoutNewRequest() {
        doAnswer(
                        inv -> {
                            at(3);
                            return new LastMealSuggester.Suggested("1", "test");
                        })
                .when(suggester)
                .suggest(any());
        service.refresh(MEMBER, DAY);
        complete();
        assertFailedWithoutConsumption();
    }

    @Test
    void missingServingConsumesNoCandidate() {
        when(foods.findActiveFoodsBySourceIds(anyCollection()))
                .thenReturn(
                        List.of(
                                new LastMealFoodView(
                                        20L,
                                        "D101-004310000-0001",
                                        "저열량 채소",
                                        n(1),
                                        n(0),
                                        n(0),
                                        n(0),
                                        null,
                                        false)));
        service.refresh(MEMBER, DAY);
        complete();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.NO_CANDIDATE);
        assertThat(saved().getRefreshCount()).isEqualTo(1);
        verifyNoInteractions(suggester);
    }

    @Test
    void calculationExceptionDoesNotConsume() {
        service.refresh(MEMBER, DAY);
        when(meals.dailyNutritionTotals(MEMBER, DAY, DAY)).thenThrow(new RuntimeException("계산 실패"));
        complete();
        assertFailedWithoutConsumption();
        verifyNoInteractions(suggester);
    }

    @Test
    void persistenceFailureRetriesCleanup() {
        doThrow(new RuntimeException("저장 실패"))
                .doCallRealMethod()
                .when(writer)
                .finishCombo(any(), any(), any(), any());
        service.refresh(MEMBER, DAY);
        complete();
        assertFailedWithoutConsumption();
        verify(writer).finishCombo(any(), eq(LastMealRefreshResult.AI_FAILED), isNull(), isNull());
    }

    @Test
    void cleanupFailureIsContained() {
        doThrow(new RuntimeException("저장 실패")).when(writer).finishCombo(any(), any(), any(), any());
        service.refresh(MEMBER, DAY);
        assertThatCode(this::complete).doesNotThrowAnyException();
        verify(writer, times(2)).finishCombo(any(), any(), any(), any());
        assertThat(saved().getRefreshCount()).isZero();
    }

    void assertFailedWithoutConsumption() {
        assertThat(saved().getRefreshRequestedAt()).isNull();
        assertThat(saved().getLastRefreshResult()).isEqualTo(LastMealRefreshResult.AI_FAILED);
        assertThat(saved().getRefreshCount()).isZero();
        assertThat(pages.findByRecommendationIdOrderByCreatedAtAscRefreshNoAsc(saved().getId()))
                .isEmpty();
    }

    void replaceWithPendingRetry() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        s -> {
                            recommendations.deleteAllOfMember(MEMBER);
                            recommendations.flush();
                            recommendations.saveAndFlush(
                                    LastMealRecommendation.firstAttemptFailed(
                                            MEMBER, DAY, basis(1600), DAY.atTime(18, 0)));
                        });
    }

    void assertOnlyRefreshPageWithoutNotification() {
        var r = saved();
        assertThat(r.getStatus()).isEqualTo(LastMealRecommendationStatus.UNAVAILABLE);
        assertThat(r.getNextAttemptAt()).isNull();
        assertThat(r.getAttemptCount()).isEqualTo(1);
        assertThat(r.getItem()).isNull();
        assertThat(r.getRefreshCount()).isEqualTo(1);
        assertThat(queries.get(MEMBER, DAY).status()).isEqualTo(LastMealView.Status.UNAVAILABLE);
        assertThat(queries.get(MEMBER, DAY).pages()).hasSize(1);
        assertThat(queries.get(MEMBER, DAY).pages().getFirst().item().getFoodId()).isEqualTo(20L);
        assertThat(recommendations.findDueRetries(DAY.atTime(18, 10))).isEmpty();
        verifyNoInteractions(notifier);
    }

    @Test
    void refreshSuccessStopsSubsequentBatchRetry() {
        replaceWithPendingRetry();
        doReturn(new LastMealSuggester.Suggested("2", "test")).when(suggester).suggest(any());
        service.refresh(MEMBER, DAY);
        complete();
        batch.run();
        assertOnlyRefreshPageWithoutNotification();
        verify(suggester, times(1)).suggest(any());
    }

    @Test
    void refreshDuringBatchAiDiscardsPreparedRetryResult() {
        replaceWithPendingRetry();
        doAnswer(
                        inv -> {
                            service.refresh(MEMBER, DAY);
                            doReturn(new LastMealSuggester.Suggested("2", "test"))
                                    .when(suggester)
                                    .suggest(any());
                            complete();
                            return new LastMealSuggester.Suggested("1", "test");
                        })
                .when(suggester)
                .suggest(any());
        batch.run();
        assertOnlyRefreshPageWithoutNotification();
        verify(suggester, times(2)).suggest(any());
    }

    @Test
    void concurrentRequestsAcceptOnlyOne() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        try {
            var ready = new CountDownLatch(2);
            var start = new CountDownLatch(1);
            Callable<String> call =
                    () -> {
                        ready.countDown();
                        start.await();
                        try {
                            service.refresh(MEMBER, DAY);
                            return "accepted";
                        } catch (BusinessException e) {
                            return e.getErrorCode().name();
                        }
                    };
            var first = pool.submit(call);
            var second = pool.submit(call);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("accepted", "LAST_MEAL_REFRESH_IN_PROGRESS");
            assertThat(tasks).hasSize(1);
            assertThat(saved().getRefreshCount()).isZero();
        } finally {
            pool.shutdownNow();
        }
    }
}
