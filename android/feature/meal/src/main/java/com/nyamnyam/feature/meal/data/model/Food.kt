package com.nyamnyam.feature.meal.data.model

import java.math.BigDecimal

/**
 * 음식 목록의 음식 하나(`FoodResponse`). 영양은 100그램당 값이며, 양을 곱한 영양은 다음 단계(양 입력)가 계산한다(REQ-MEAL-03).
 */
data class Food(
    val id: Long,
    val name: String,
    val kcalPer100g: BigDecimal,
    val carbohydrateGPer100g: BigDecimal,
    val proteinGPer100g: BigDecimal,
    val fatGPer100g: BigDecimal,
)

/**
 * 음식 검색 결과 한 페이지. [totalCount]는 검색 조건에 맞는 전체 건수다.
 *
 * @property page 0부터 시작하는 페이지 번호
 */
data class FoodPage(
    val foods: List<Food>,
    val page: Int,
    val totalCount: Long,
)
