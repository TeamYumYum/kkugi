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
 * @property macroGoals 영양소별 하루 목표(그램). 지금 코칭 계획의 탄단지 비율로 계산한다. 계획을 읽지 못했으면 null이다
 */
data class DailyMeals(
    val date: LocalDate,
    val meals: List<MealSummary>,
    val total: Nutrition,
    val targetKcal: BigDecimal? = null,
    val macroGoals: MacroGoals? = null,
)

/**
 * 영양소별 하루 목표(그램, 반올림한 정수). 목표 칼로리 × 비율(%) / 100을 g당 칼로리(탄수화물·단백질 4, 지방 9)로 나눈다.
 * 지난 날짜도 지금 계획의 비율을 쓴다. 날짜별 비율은 서버가 주지 않는다.
 */
data class MacroGoals(
    val carbohydrateG: Int,
    val proteinG: Int,
    val fatG: Int,
)

/**
 * 식사 하나의 목록용 요약.
 *
 * @property mealType 식사 구분 이름(`BREAKFAST`, `LUNCH`, `DINNER`, `SNACK`)
 * @property eatenAt 식사한 한국 시각
 * @property foodNames 저장한 순서대로의 음식 이름. 음식 목록에 없는 음식도 들어 있다
 * @property photoUrl 사진을 읽는 주소(10분 유효). 사진 없는 식사이거나 S3로 옮기기 전 사진이면 null이다
 * @property foods 저장한 순서대로의 음식 이름과 칼로리. [foodNames]와 같은 순서다
 */
data class MealSummary(
    val id: Long,
    val mealType: String,
    val eatenAt: LocalTime,
    val foodNames: List<String>,
    val nutrition: Nutrition,
    val photoUrl: String? = null,
    val foods: List<MealFoodSummary> = emptyList(),
)

/**
 * 식사 안의 음식 하나.
 *
 * @property kcal 이 음식의 칼로리. 음식 목록에 없는 음식(`listed=false`)은 영양 정보가 없어 null이다
 */
data class MealFoodSummary(
    val name: String,
    val kcal: BigDecimal?,
)

/** 칼로리와 탄수화물·단백질·지방(그램). 서버가 반올림한 값이다(Q-MEAL-19) */
data class Nutrition(
    val kcal: BigDecimal,
    val carbohydrateG: BigDecimal,
    val proteinG: BigDecimal,
    val fatG: BigDecimal,
)
