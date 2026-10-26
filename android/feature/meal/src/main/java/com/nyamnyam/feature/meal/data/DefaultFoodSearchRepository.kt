package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.FoodResponse
import com.nyamnyam.core.network.service.MealService
import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.FoodPage
import javax.inject.Inject

/** [FoodSearchRepository] 구현. 음식 검색 API(`GET /api/v1/foods`)를 부른다. */
class DefaultFoodSearchRepository
    @Inject
    constructor(
        private val service: MealService,
    ) : FoodSearchRepository {
        override suspend fun search(
            keyword: String,
            page: Int,
        ): FoodPage {
            val response = apiCall({ service.searchFoods(keyword, page, FoodSearchRepository.PAGE_SIZE) }) { it.data }
            return FoodPage(
                foods = response.items.map(FoodResponse::toFood),
                page = response.page,
                totalCount = response.totalElements,
            )
        }
    }

private fun FoodResponse.toFood() =
    Food(
        id = id,
        name = name,
        kcalPer100g = nutritionPer100g.kcal,
        carbohydrateGPer100g = nutritionPer100g.carbohydrateG,
        proteinGPer100g = nutritionPer100g.proteinG,
        fatGPer100g = nutritionPer100g.fatG,
    )
