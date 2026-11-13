package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.MealItemRequest
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.service.MealService
import javax.inject.Inject

/** 기존 POST /api/v1/meals 계약으로만 저장하며, 성공 응답을 받은 뒤 완료 화면에 전달한다. */
class DefaultMealSaveRepository
    @Inject
    constructor(
        private val service: MealService,
    ) : MealSaveRepository {
        override suspend fun save(input: MealSaveInput): SavedMeal {
            val request =
                MealSaveRequest(
                    clientUuid = input.clientUuid,
                    clientRevision = input.clientRevision,
                    eatenAt = input.eatenAt,
                    mealType = MealSaveRequest.MealType.valueOf(input.mealType),
                    items =
                        input.items.map {
                            MealItemRequest(
                                candidateRegionNo = it.candidateRegionNo,
                                candidateRank = it.candidateRank,
                                foodId = it.foodId,
                                grams = it.grams,
                                foodName = it.foodName,
                            )
                        },
                    photoRecognitionId = input.photoRecognitionId,
                )
            val response = apiCall({ service.saveMeal(request) }) { it.data }
            return SavedMeal(
                id = response.id,
                mealType = response.mealType.name,
                foodNames = response.items.map { it.foodName },
                totalKcal = response.totalNutrition.kcal,
                newBadges = response.newBadges.map { EarnedBadge(it.code, it.name, it.description, it.earnedAt) },
            )
        }
    }
