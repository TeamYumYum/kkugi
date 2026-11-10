package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeLastMealFood
import com.nyamnyam.feature.home.data.model.HomeMealNutrition
import com.nyamnyam.feature.home.data.model.LastMealStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

/** 플랜 S15P31E101-601 T1~T4. 꾸기 말풍선이 추천·상황·날짜에 따라 바르게 고르는지 본다(D6). */
class HomeBubbleTest {
    private val lunch = 13
    private val recommended = lastMeal(LastMealStatus.RECOMMENDED)

    // T1
    @Test
    fun recommendationWins() {
        val bubble = homeBubble(HomeUiState(calorie = calorieOf(1280), lastMeal = recommended), lunch)
        bubble as HomeBubble.Recommendation
        assertTrue(bubble.text.contains("김밥"))
        assertEquals(recommended, bubble.lastMeal)
    }

    // T1. 목표를 채워 추천이 없거나 만들지 못했으면 준비 문구다
    @Test
    fun noRecommendationFallsBackToCanned() {
        listOf(LastMealStatus.GOAL_MET, LastMealStatus.UNAVAILABLE).forEach { status ->
            val bubble = homeBubble(HomeUiState(calorie = calorieOf(1280), lastMeal = lastMeal(status)), lunch)
            assertTrue(bubble is HomeBubble.Canned)
        }
    }

    // T2
    @Test
    fun cannedBySituation() {
        val cases =
            mapOf(
                calorieOf(0) to BubbleSituation.NOT_STARTED,
                calorieOf(1280) to BubbleSituation.PLENTY,
                calorieOf(1900) to BubbleSituation.ALMOST,
                calorieOf(2300) to BubbleSituation.OVER,
                calorieOf(500).copy(goalReady = false, targetKcal = null, remainingKcal = null) to BubbleSituation.CALCULATING,
            )
        cases.forEach { (calorie, situation) ->
            assertEquals(situation, situationOf(calorie))
            val bubble = homeBubble(HomeUiState(calorie = calorie), lunch) as HomeBubble.Canned
            assertTrue(bubble.text in HomeTexts.bubblePool(situation, lunch))
        }
        assertTrue(homeBubble(HomeUiState(calorie = calorieOf(1280)), lunch)!!.text in HomeTexts.bubblePool(BubbleSituation.PLENTY, lunch))
        assertTrue(homeBubble(HomeUiState(calorie = calorieOf(0)), 8)!!.text in HomeTexts.bubblePool(BubbleSituation.NOT_STARTED, 8))
    }

    // T3
    @Test
    fun sameDaySameText() {
        val first = homeBubble(HomeUiState(calorie = calorieOf(1280)), lunch)
        val again = homeBubble(HomeUiState(calorie = calorieOf(1300)), lunch)
        assertEquals(first, again)
        val texts = (0..6).map { homeBubble(HomeUiState(calorie = calorieOf(1280, date = "2026-10-2$it")), lunch)!!.text }.toSet()
        assertEquals(HomeTexts.bubblePool(BubbleSituation.PLENTY, lunch).toSet(), texts)
    }

    // T4
    @Test
    fun hiddenWhenOfflineOrNoCalorie() {
        assertNull(homeBubble(HomeUiState(calorie = calorieOf(1280), lastMeal = recommended, isOffline = true), lunch))
        assertNull(homeBubble(HomeUiState(lastMeal = recommended), lunch))
    }

    private fun lastMeal(status: LastMealStatus): HomeLastMeal {
        val per100 = HomeMealNutrition(BigDecimal("140"), BigDecimal("20"), BigDecimal("5"), BigDecimal("4"))
        val portion = HomeMealNutrition(BigDecimal("350"), BigDecimal("50"), BigDecimal("12.5"), BigDecimal("10"))
        val food = HomeLastMealFood(42, "김밥", 250, portion, per100).takeIf { status == LastMealStatus.RECOMMENDED }
        return HomeLastMeal(status, false, food, "부족한 영양 보충")
    }
}
