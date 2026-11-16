package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.apiCallUnit
import com.nyamnyam.core.network.generated.model.MealChangeRequest
import com.nyamnyam.core.network.generated.model.MealDetailItemResponse
import com.nyamnyam.core.network.generated.model.MealDetailResponse
import com.nyamnyam.core.network.generated.model.MealItemRequest
import com.nyamnyam.core.network.service.MealMutationService
import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.EditableMealItem
import com.nyamnyam.feature.meal.data.model.MealChangeInput
import com.nyamnyam.feature.meal.data.model.Nutrition
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/** [MealMutationRepository] 구현. 식사 상세·수정·삭제 API(`/api/v1/meals/{mealId}`)를 부른다. */
class DefaultMealMutationRepository
    @Inject
    constructor(
        private val service: MealMutationService,
        private val photoCache: MealPhotoCache = MealPhotoCache(),
    ) : MealMutationRepository {
        override suspend fun load(mealId: Long): EditableMeal = apiCall({ service.getMeal(mealId) }) { it.data }.toEditableMeal()

        override suspend fun change(
            mealId: Long,
            input: MealChangeInput,
        ) {
            val request =
                MealChangeRequest(
                    eatenAt = input.eatenAt,
                    mealType = MealChangeRequest.MealType.valueOf(input.mealType),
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
                )
            apiCall({ service.changeMeal(mealId, request) }) { it.data }
            photoCache.invalidate(mealId)
        }

        override suspend fun delete(mealId: Long) {
            apiCallUnit { service.deleteMeal(mealId) }
            photoCache.invalidate(mealId)
        }
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

private fun MealDetailResponse.toEditableMeal(): EditableMeal =
    EditableMeal(
        id = id,
        // 서버는 +09:00으로 주지만, 오프셋이 달라도 한국 시각으로 바꾼다
        eatenAt =
            OffsetDateTime
                .parse(eatenAt)
                .atZoneSameInstant(KOREA)
                .toLocalDateTime(),
        mealType = mealType.name,
        items = items.map { it.toEditableItem() },
        totalKcal = totalNutrition.kcal,
    )

private fun MealDetailItemResponse.toEditableItem(): EditableMealItem {
    val catalogId = foodId.takeIf { listed }
    return EditableMealItem(
        foodId = catalogId,
        foodName = foodName,
        grams = if (catalogId == null) null else grams,
        nutrition =
            if (catalogId == null) {
                null
            } else {
                Nutrition(nutrition.kcal, nutrition.carbohydrateG, nutrition.proteinG, nutrition.fatG)
            },
        candidateRegionNo = candidateRegionNo,
        candidateRank = candidateRank,
    )
}
