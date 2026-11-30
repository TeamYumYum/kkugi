package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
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
import kotlinx.coroutines.CancellationException
import java.time.OffsetDateTime
import java.time.ZoneId
import javax.inject.Inject

/**
 * [MealMutationRepository] 구현. 식사 상세·수정·삭제 API(`/api/v1/meals/{mealId}`)를 부른다.
 * 수정·삭제는 `If-Match`에 회원이 본 버전을, `Idempotency-Key`에 받은 키를 그대로 보낸다. 버전 충돌이면 최신 식사를 한 번 다시 읽는다.
 */
class DefaultMealMutationRepository
    @Inject
    constructor(
        private val service: MealMutationService,
        private val photoCache: MealPhotoCache = MealPhotoCache(),
    ) : MealMutationRepository {
        override suspend fun load(mealId: Long): EditableMeal = apiCall({ service.getMeal(mealId) }) { it.data }.toEditableMeal()

        override suspend fun change(
            mealId: Long,
            expectedVersion: Long,
            input: MealChangeInput,
            idempotencyKey: String,
        ): Long {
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
            val changed =
                onVersionConflict(mealId) {
                    apiCall({ service.changeMeal(mealId, ifMatchOf(expectedVersion), idempotencyKey, request) }) { it.data }
                }
            photoCache.invalidate(mealId)
            return changed.version
        }

        override suspend fun delete(
            mealId: Long,
            expectedVersion: Long,
            idempotencyKey: String,
        ) {
            onVersionConflict(mealId) {
                apiCallUnit { service.deleteMeal(mealId, ifMatchOf(expectedVersion), idempotencyKey) }
            }
            photoCache.invalidate(mealId)
        }

        /**
         * 409 `MEAL_VERSION_CONFLICT`면 최신 식사를 다시 읽어 [MealVersionConflictException]으로 바꾼다. 다시 읽은 결과가 `NOT_FOUND`면
         * 그사이 지워진 것이므로 그 오류를 그대로 던진다. 다른 이유로 다시 읽지 못하면 최신 식사 없이 충돌만 알린다.
         */
        private suspend fun <T> onVersionConflict(
            mealId: Long,
            write: suspend () -> T,
        ): T =
            try {
                write()
            } catch (e: ApiException) {
                if (e.code != VERSION_CONFLICT) throw e
                photoCache.invalidate(mealId)
                val latest =
                    try {
                        load(mealId)
                    } catch (c: CancellationException) {
                        throw c
                    } catch (reload: ApiException) {
                        if (reload.code == NOT_FOUND) throw reload
                        null
                    }
                throw MealVersionConflictException(latest, e)
            }

        private companion object {
            const val VERSION_CONFLICT = "MEAL_VERSION_CONFLICT"
            const val NOT_FOUND = "NOT_FOUND"
        }
    }

/** 식사 버전을 `If-Match`에 넣는 RFC 9110 강한 ETag(`"3"`)로 바꾼다. 서버는 따옴표 없는 정수도 받는다 */
internal fun ifMatchOf(version: Long): String = "\"$version\""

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
        version = version,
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
