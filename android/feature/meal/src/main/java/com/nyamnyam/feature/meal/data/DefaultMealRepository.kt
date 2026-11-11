package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.CoachingPlanResponse
import com.nyamnyam.core.network.generated.model.DailyMealsResponse
import com.nyamnyam.core.network.generated.model.MealDetailResponse
import com.nyamnyam.core.network.generated.model.MealNutritionValueResponse
import com.nyamnyam.core.network.service.CoachingService
import com.nyamnyam.core.network.service.MealService
import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MacroGoals
import com.nyamnyam.feature.meal.data.model.MealFoodSummary
import com.nyamnyam.feature.meal.data.model.MealSummary
import com.nyamnyam.feature.meal.data.model.Nutrition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/**
 * [MealRepository] 구현. 날짜별 목록 API(`GET /api/v1/meals?date=`)를 불러 [DailyMeals]로 바꾼다.
 * 그날 목표 칼로리는 칼로리 요약 API(`GET /api/v1/daily-summaries/{date}`)에서 함께 읽는다(REQ-COACH-03, 플랜 S15P31E101-383 D1).
 * 영양소별 목표는 코칭 계획 API(`GET /api/v1/coaching-plan/me`)의 탄단지 비율로 계산한다([MacroGoals]).
 * 식사는 기기에 보관하지 않는다(ADR-0023). 목록 실패는 모두 `ApiException`으로 던진다.
 */
class DefaultMealRepository
    @Inject
    constructor(
        private val service: MealService,
        private val coachingService: CoachingService,
    ) : MealRepository {
        override suspend fun loadDay(date: LocalDate): DailyMeals =
            coroutineScope {
                val target = async { targetKcal(date) }
                val plan = async { coachingPlan() }
                val meals = apiCall({ service.listMealsByDate(date.toString()) }) { it.data }
                val targetKcal = target.await()
                meals.toDailyMeals(targetKcal, plan.await()?.macroGoals(targetKcal))
            }

        /** 계획을 읽지 못하면 null이다. 영양소 목표 실패로 식사 목록까지 실패하게 하지 않는다 */
        private suspend fun coachingPlan(): CoachingPlanResponse? =
            try {
                apiCall({ coachingService.getCoachingPlan() }) { it.data }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

        /** 목표가 없거나 읽지 못하면 null이다. 목표 실패로 식사 목록까지 실패하게 하지 않는다(D2) */
        private suspend fun targetKcal(date: LocalDate): BigDecimal? =
            try {
                apiCall({ coachingService.dailySummary(date.toString()) }) { it.data }.takeIf { it.goalReady }?.targetKcal
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

private fun DailyMealsResponse.toDailyMeals(
    targetKcal: BigDecimal?,
    macroGoals: MacroGoals?,
): DailyMeals =
    DailyMeals(
        date = LocalDate.parse(date),
        meals = meals.map { it.toSummary() },
        total = totalNutrition.toNutrition(),
        targetKcal = targetKcal,
        macroGoals = macroGoals,
    )

private val KCAL_PER_GRAM_CARB_PROTEIN = BigDecimal(4)
private val KCAL_PER_GRAM_FAT = BigDecimal(9)
private val PERCENT = BigDecimal(100)

/** 그날 목표 칼로리(없으면 계획의 목표 칼로리) × 비율(%) / 100 ÷ g당 칼로리를 반올림한다 */
private fun CoachingPlanResponse.macroGoals(dayTargetKcal: BigDecimal?): MacroGoals {
    val kcal = dayTargetKcal ?: targetKcal

    fun grams(
        ratio: BigDecimal,
        kcalPerGram: BigDecimal,
    ): Int = kcal.multiply(ratio).divide(PERCENT.multiply(kcalPerGram), 0, RoundingMode.HALF_UP).toInt()
    return MacroGoals(
        carbohydrateG = grams(carbRatio, KCAL_PER_GRAM_CARB_PROTEIN),
        proteinG = grams(proteinRatio, KCAL_PER_GRAM_CARB_PROTEIN),
        fatG = grams(fatRatio, KCAL_PER_GRAM_FAT),
    )
}

private fun MealDetailResponse.toSummary(): MealSummary =
    MealSummary(
        id = id,
        mealType = mealType.name,
        // 서버는 +09:00으로 주지만, 오프셋이 달라도 한국 시각으로 보이게 바꾼다
        eatenAt =
            OffsetDateTime
                .parse(eatenAt)
                .atZoneSameInstant(KOREA)
                .toLocalTime(),
        foodNames = items.map { it.foodName },
        nutrition = totalNutrition.toNutrition(),
        photoUrl = photo?.photoUrl,
        foods = items.map { item -> MealFoodSummary(name = item.foodName, kcal = item.nutrition.kcal.takeIf { item.listed }) },
    )

private fun MealNutritionValueResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)
