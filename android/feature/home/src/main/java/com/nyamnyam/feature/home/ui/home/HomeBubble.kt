package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.LastMealStatus
import com.nyamnyam.feature.home.data.model.TodayCalorie

/** 꾸기 말풍선 하나(시안 G H1의 `.gbub`, S15P31E101-601 D6) */
internal sealed interface HomeBubble {
    val text: String

    /** 마지막 끼니 추천이 있을 때. 누르면 추천 카드를 시트로 연다 */
    data class Recommendation(
        override val text: String,
        val lastMeal: HomeLastMeal,
    ) : HomeBubble

    /** 추천이 없을 때의 준비 문구. 누르면 요약 시트를 연다 */
    data class Canned(
        override val text: String,
    ) : HomeBubble
}

/** 준비 문구를 고르는 상황 */
internal enum class BubbleSituation { CALCULATING, NOT_STARTED, PLENTY, ALMOST, OVER }

/** 남은 칼로리가 목표의 이 비율 이하이면 "거의 채움"이다 */
private const val ALMOST_RATIO = 0.15

/**
 * 지금 보일 말풍선. 오프라인이거나 오늘 칼로리가 없으면 null이다(E1은 말풍선을 숨긴다).
 * 추천([LastMealStatus.RECOMMENDED], 음식 있음)이 있으면 추천이 이긴다. 없으면 상황과 시간대의 준비 문구에서 하나를 고른다.
 * 같은 날·같은 상황에서는 같은 문구가 나오도록 날짜로 고른다. 화면을 열 때마다 말이 바뀌면 산만하기 때문이다.
 *
 * @param hour 한국 시간의 지금 시(0~23). 시간대 문구를 고른다
 */
internal fun homeBubble(
    state: HomeUiState,
    hour: Int,
): HomeBubble? {
    if (state.isOffline) return null
    val calorie = state.calorie ?: return null
    val lastMeal = state.lastMeal
    val food = lastMeal?.food
    if (lastMeal != null && lastMeal.status == LastMealStatus.RECOMMENDED && food != null) {
        return HomeBubble.Recommendation(HomeTexts.bubbleRecommendation(food.name), lastMeal)
    }
    val situation = situationOf(calorie)
    val pool = HomeTexts.bubblePool(situation, hour)
    val index = Math.floorMod(calorie.date.toEpochDay() + situation.ordinal, pool.size.toLong()).toInt()
    return HomeBubble.Canned(pool[index])
}

internal fun situationOf(calorie: TodayCalorie): BubbleSituation {
    val target = calorie.targetKcal
    val remaining = calorie.remainingKcal
    return when {
        !calorie.goalReady || target == null || remaining == null -> BubbleSituation.CALCULATING
        calorie.intakeKcal == 0 -> BubbleSituation.NOT_STARTED
        remaining < 0 -> BubbleSituation.OVER
        remaining <= target * ALMOST_RATIO -> BubbleSituation.ALMOST
        else -> BubbleSituation.PLENTY
    }
}
