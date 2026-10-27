package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.MealDetailItemResponse
import com.nyamnyam.core.network.generated.model.MealDetailResponse
import com.nyamnyam.core.network.generated.model.MealNutritionValueResponse
import com.nyamnyam.core.network.generated.model.MealPhotoResponse
import com.nyamnyam.core.network.generated.model.NutritionResponse
import com.nyamnyam.core.network.generated.model.RecognitionCandidateResponse
import com.nyamnyam.core.network.service.MealDetailService
import com.nyamnyam.feature.meal.data.model.MealDetail
import com.nyamnyam.feature.meal.data.model.MealDetailItem
import com.nyamnyam.feature.meal.data.model.MealPhoto
import com.nyamnyam.feature.meal.data.model.Nutrition
import com.nyamnyam.feature.meal.data.model.RecognitionCandidate
import com.nyamnyam.feature.meal.data.model.RecognitionStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/**
 * [MealDetailRepository] 구현. 상세 API(`GET /api/v1/meals/{mealId}`)와 사진 API를 불러 모델로 바꾼다.
 * 식사와 사진은 기기에 보관하지 않는다(ADR-0023). 실패는 모두 `ApiException`으로 던진다.
 */
class DefaultMealDetailRepository
    @Inject
    constructor(
        private val service: MealDetailService,
    ) : MealDetailRepository {
        override suspend fun loadMeal(mealId: Long): MealDetail = apiCall({ service.getMeal(mealId) }) { it.data }.toMealDetail()

        override suspend fun loadPhoto(recognitionId: Long): ByteArray {
            val body = apiCall({ service.getMealPhoto(recognitionId) }) { it }
            // 본문 읽기는 연결 상태에 따라 막힐 수 있어 IO 스레드에서 한다
            return withContext(Dispatchers.IO) {
                try {
                    body.use { it.bytes() }
                } catch (e: IOException) {
                    throw ApiException(status = null, code = ApiException.NETWORK, cause = e)
                }
            }
        }
    }

private val KOREA: ZoneId = ZoneId.of("Asia/Seoul")

private fun MealDetailResponse.toMealDetail(): MealDetail =
    MealDetail(
        id = id,
        mealType = mealType.name,
        // 서버는 +09:00으로 주지만, 오프셋이 달라도 한국 시각으로 보이게 바꾼다
        eatenAt =
            OffsetDateTime
                .parse(eatenAt)
                .atZoneSameInstant(KOREA)
                .toLocalDateTime(),
        items = items.map { it.toItem() },
        total = totalNutrition.toNutrition(),
        photo = photo?.toPhoto(),
    )

private fun MealDetailItemResponse.toItem(): MealDetailItem =
    MealDetailItem(
        name = foodName,
        grams = grams.takeIf { listed },
        // 목록에 없는 음식은 서버가 0을 주지만 영양을 모르는 것이므로 0으로 보이지 않는다
        nutrition = nutrition.toNutrition().takeIf { listed },
        candidateRank = candidateRank,
    )

private fun MealPhotoResponse.toPhoto(): MealPhoto =
    MealPhoto(
        recognitionId = recognitionId,
        status = if (status == MealPhotoResponse.Status.RECOGNIZED) RecognitionStatus.RECOGNIZED else RecognitionStatus.FAILED,
        corrected = corrected,
        candidates = candidates.sortedBy { it.rank }.map { it.toCandidate() },
    )

private fun RecognitionCandidateResponse.toCandidate(): RecognitionCandidate {
    val listed = foodId != null
    return RecognitionCandidate(
        rank = rank,
        name = foodName,
        grams = grams.takeIf { listed },
        nutrition = nutrition.toNutrition().takeIf { listed },
    )
}

private fun MealNutritionValueResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)

private fun NutritionResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)
