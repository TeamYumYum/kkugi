package com.nyamnyam.feature.meal.ui.foodsearch

import com.nyamnyam.feature.meal.data.model.Food

/**
 * [FoodSearchScreen]이 그리는 불변 상태.
 *
 * @property keyword 입력창의 글자 그대로
 * @property searchedKeyword [foods]를 찾은 검색어. 아직 결과를 받지 않았으면 null
 * @property isLoading 첫 페이지를 읽는 중
 * @property isLoadingMore 다음 페이지를 읽는 중
 * @property selectedFoods 담은 음식. 검색어가 바뀌어도 유지한다(Q-MEAL-16)
 */
data class FoodSearchUiState(
    val keyword: String = "",
    val searchedKeyword: String? = null,
    val foods: List<Food> = emptyList(),
    val totalCount: Long = 0,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val failure: FoodSearchFailure? = null,
    val selectedFoods: List<Food> = emptyList(),
) {
    val hasMore: Boolean get() = foods.size < totalCount

    fun isSelected(food: Food): Boolean = selectedFoods.any { it.id == food.id }
}

/**
 * 검색 실패. [page]가 0이면 첫 페이지를, 그 밖이면 다음 페이지를 읽지 못한 것이다. 다시 시도는 그 페이지를 다시 읽는다.
 */
data class FoodSearchFailure(
    val reason: FoodSearchFailureReason,
    val page: Int,
)

enum class FoodSearchFailureReason { NETWORK, OTHER }
