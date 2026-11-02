package com.nyamnyam.feature.meal.data.model

import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalTime

/**
 * 하루의 식사 목록과 하루 합계(`DailyMealsResponse`, REQ-MEAL-08). 서버 값을 그대로 옮기며 메모리에만 둔다(ADR-0023).
 *
 * @property meals 식사한 시각 오름차순
 * @property total 서버가 항목 값을 더한 하루 합계. 화면의 음식별 값을 모두 더한 것과 같다(Q-MEAL-19)
 * @property targetKcal 그날 하루 목표 칼로리(REQ-COACH-03). 목표가 아직 없거나 읽지 못했으면 null이다
 */
data class DailyMeals(
    val date: LocalDate,
    val meals: List<MealSummary>,
    val total: Nutrition,
    val targetKcal: BigDecimal? = null,
)

/**
 * 식사 하나의 목록용 요약.
 *
 * @property mealType 식사 구분 이름(`BREAKFAST`, `LUNCH`, `DINNER`, `SNACK`)
 * @property eatenAt 식사한 한국 시각
 * @property foodNames 저장한 순서대로의 음식 이름. 음식 목록에 없는 음식도 들어 있다
 */
data class MealSummary(
    val id: Long,
    val mealType: String,
    val eatenAt: LocalTime,
    val foodNames: List<String>,
    val nutrition: Nutrition,
)

/** 칼로리와 탄수화물·단백질·지방(그램). 서버가 반올림한 값이다(Q-MEAL-19) */
data class Nutrition(
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
)
