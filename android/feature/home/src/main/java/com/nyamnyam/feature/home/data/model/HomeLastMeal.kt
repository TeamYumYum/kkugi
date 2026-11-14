package com.nyamnyam.feature.home.data.model

import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * 오늘의 마지막 끼니 추천(`GET /api/v1/last-meal-recommendations/{date}`). 홈 카드가 쓰는 값만 담는다.
 *
 * [status]·[hidden]·[food]·[reason]은 서버의 기존 필드처럼 배치 추천 기준이다. [food]는 배치 조합의 첫 음식이며,
 * 조합 전체와 다시 추천으로 생긴 장은 [pages]에 있다(docs/design/last-meal-recommendation.md 2.1).
 *
 * @property date 추천 날짜(한국 시간). 다시 추천을 요청하고 진행을 다시 읽을 때 같은 날짜를 쓴다. 테스트 대역은 비워 둘 수 있다
 * @property pages 배치 장과 성공한 다시 추천 장. 오래된 순서다. 추천 음식이 없으면 비어 있다
 * @property refreshRemaining 남은 다시 추천 횟수. 하루 횟수는 서버 설정(`max-refreshes`)이 정하므로 앱이 따로 세지 않는다
 * @property refreshing 서버가 다시 추천을 처리하는 중이다. 진행 표시는 서버 `refresh-timeout`(기본 2분)이 지나면 서버가 지운다
 * @property lastRefreshResult 마지막 다시 추천 결과. 요청한 적이 없으면 null이다. 진행이 만료되면 [LastMealRefreshResult.AI_FAILED]다
 * @property refreshBlockedReason 지금 다시 추천을 할 수 없는 이유. 할 수 있으면 null이다
 */
data class HomeLastMeal(
    val status: LastMealStatus,
    val hidden: Boolean,
    val food: HomeLastMealFood?,
    val reason: String?,
    val pages: List<HomeLastMealPage> = emptyList(),
    val refreshRemaining: Int = 0,
    val refreshing: Boolean = false,
    val lastRefreshResult: LastMealRefreshResult? = null,
    val refreshBlockedReason: LastMealRefreshBlockedReason? = null,
    val date: LocalDate? = null,
) {
    /**
     * 카드를 거두는 시각. 첫 장(배치 장)의 생성 시각에서 [VISIBLE_FOR]가 지난 때다(제품 결정 2026-11-14). 장이 없으면 null이다.
     *
     * 배치 장의 시각은 추천 행을 만든 시각이다. 서버가 AI 실패로 10분 간격 재시도(최대 30분)를 하면 알림은 그만큼 늦게 가지만
     * 이 시각은 그대로다. 그래서 카드는 알림 기준으로 최대 30분 일찍 사라질 수 있다. 서버가 `expiresAt`을 주면 정확해진다.
     */
    val expiresAt: Instant?
        get() = pages.firstOrNull()?.createdAt?.plus(VISIBLE_FOR)

    /** 다시 추천 버튼을 누를 수 있는가. 진행 중이거나, 남은 횟수가 없거나, 서버가 막은 이유가 있으면 누를 수 없다 */
    val canRefresh: Boolean
        get() = !refreshing && refreshRemaining > 0 && refreshBlockedReason == null

    /**
     * [now]에 홈 카드를 보일지. 숨김(저녁 기록)이 아니고, 음식 추천이며, [expiresAt] 전이어야 한다.
     * 장이 없으면 [expiresAt]을 알 수 없으므로 보이지 않는다.
     */
    fun isVisibleAt(now: Instant): Boolean {
        val until = expiresAt ?: return false
        return !hidden && status == LastMealStatus.RECOMMENDED && now < until
    }

    companion object {
        /** 추천 카드가 보이는 시간(제품 결정 2026-11-14, 시안 E05의 `LM_HOURS`) */
        val VISIBLE_FOR: Duration = Duration.ofHours(5)
    }
}

enum class LastMealStatus { NOT_READY, RECOMMENDED, GOAL_MET, UNAVAILABLE }

/** 마지막 다시 추천의 결과. 서버 계약 `lastRefreshResult`의 값과 같다 */
enum class LastMealRefreshResult { SUGGESTED, GOAL_MET, OVER_LIMIT, NO_CANDIDATE, AI_FAILED }

/** 다시 추천을 막은 이유. 서버 계약 `refreshBlockedReason`의 값과 같고, 여럿이면 서버가 이 순서로 하나를 고른다 */
enum class LastMealRefreshBlockedReason { NOT_TODAY, NO_REMAINING, GOAL_MET, OVER_LIMIT }

/** 미달 추천에서 모자라는 영양소 */
enum class LastMealNutrient { CARBOHYDRATE, PROTEIN, FAT }

/**
 * 추천 한 장. 배치 추천이거나 성공한 다시 추천이다.
 *
 * @property createdAt 장을 만든 시각. 배치 장은 추천 행을 만든 시각이다
 * @property foods 조합의 음식들. 첫 음식이 대표다
 * @property reason 서버가 정한 추천 이유
 * @property lightDinner 남은 열량이 적어 가벼운 음식을 추천했다
 * @property insufficient 기준을 맞추는 조합이 없어 가장 가까운 조합을 추천했다. 열량만 모자라면 [shortfalls]는 비어 있다
 * @property shortfalls 목표 90%까지 모자라는 영양소와 g
 */
data class HomeLastMealPage(
    val createdAt: Instant,
    val foods: List<HomeLastMealFood>,
    val reason: String,
    val lightDinner: Boolean,
    val insufficient: Boolean,
    val shortfalls: List<HomeLastMealShortfall>,
) {
    /** 조합 전체 권장 양의 열량 합 */
    val totalKcal: BigDecimal
        get() = foods.fold(BigDecimal.ZERO) { sum, food -> sum + food.nutrition.kcal }
}

data class HomeLastMealShortfall(
    val nutrient: LastMealNutrient,
    val grams: BigDecimal,
)

/**
 * 추천 음식 하나와 권장 양.
 *
 * @property count 권장 양을 개수로 말할 수 있으면 그 개수(예: 달걀 2개). 해당 없으면 null이다
 */
data class HomeLastMealFood(
    val id: Long,
    val name: String,
    val grams: Int,
    val nutrition: HomeMealNutrition,
    val nutritionPer100g: HomeMealNutrition,
    val count: Int? = null,
)

data class HomeMealNutrition(
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
)
