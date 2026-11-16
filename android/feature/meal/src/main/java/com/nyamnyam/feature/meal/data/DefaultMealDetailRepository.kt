package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.PhotoDownloader
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.FoodNutritionResponse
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
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/**
 * [MealDetailRepository] 구현. 상세 API(`GET /api/v1/meals/{mealId}`)를 불러 모델로 바꾸고, 사진은 응답의 주소에서
 * [PhotoDownloader]로 받는다. 사진 요청에는 인증 헤더가 실리지 않는다(S15P31E101-388).
 * 식사와 사진은 기기에 보관하지 않는다(ADR-0023). 실패는 모두 `ApiException`으로 던진다.
 */
class DefaultMealDetailRepository
    @Inject
    constructor(
        private val service: MealDetailService,
        private val photoDownloader: PhotoDownloader,
        private val photoCache: MealPhotoCache = MealPhotoCache(),
    ) : MealDetailRepository {
        override suspend fun loadMeal(mealId: Long): MealDetail = apiCall({ service.getMeal(mealId) }) { it.data }.toMealDetail()

        override suspend fun loadPhoto(photoUrl: String): ByteArray = photoDownloader.download(photoUrl)

        override suspend fun loadPhoto(
            mealId: Long,
            photoUrl: String,
        ): ByteArray = photoCache.load(mealId) { photoDownloader.download(photoUrl) }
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
        candidateRegionNo = candidateRegionNo,
        candidateRank = candidateRank,
    )

private fun MealPhotoResponse.toPhoto(): MealPhoto =
    MealPhoto(
        recognitionId = recognitionId,
        photoUrl = photoUrl,
        status = if (status == MealPhotoResponse.Status.RECOGNIZED) RecognitionStatus.RECOGNIZED else RecognitionStatus.FAILED,
        corrected = corrected,
        candidates =
            regions.sortedBy { it.regionNo }.flatMap { region ->
                region.candidates.sortedBy { it.rank }.map { it.toCandidate(region.regionNo) }
            },
    )

private fun RecognitionCandidateResponse.toCandidate(regionNo: Int): RecognitionCandidate {
    val listed = foodId != null
    return RecognitionCandidate(
        regionNo = regionNo,
        rank = rank,
        name = foodName,
        grams = grams.takeIf { listed },
        nutrition = nutrition.toNutrition().takeIf { listed },
        foodId = foodId,
        nutritionPer100g = nutritionPer100g.toNutrition().takeIf { listed },
    )
}

private fun MealNutritionValueResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)

private fun FoodNutritionResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)

private fun NutritionResponse.toNutrition(): Nutrition =
    Nutrition(kcal = kcal, carbohydrateG = carbohydrateG, proteinG = proteinG, fatG = fatG)
