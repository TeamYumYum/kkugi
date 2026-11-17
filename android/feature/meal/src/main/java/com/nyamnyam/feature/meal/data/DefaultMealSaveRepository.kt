package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.badge.ShownBadgeStore
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.MealItemRequest
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import com.nyamnyam.core.network.service.MealService
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

/** 기존 POST /api/v1/meals 계약으로만 저장하며, 성공 응답을 받은 뒤 완료 화면에 전달한다. */
class DefaultMealSaveRepository
    @Inject
    constructor(
        private val service: MealService,
        private val shownBadges: ShownBadgeStore,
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
                    fromLastMealCard = input.fromLastMealCard,
                )
            val response = apiCall({ service.saveMeal(request) }) { it.data }
            markBadgesShown(response.newBadges.mapTo(mutableSetOf()) { it.code })
            return SavedMeal(
                id = response.id,
                mealType = response.mealType.name,
                foodNames = response.items.map { it.foodName },
                totalKcal = response.totalNutrition.kcal,
                newBadges = response.newBadges.map { EarnedBadge(it.code, it.name, it.description, it.earnedAt) },
            )
        }

        /**
         * 저장 직후 이 배지들을 시트로 띄운다. 본 것으로 적어 성장 탭이 같은 배지를 다시 띄우지 않게 한다(S15P31E101-675).
         * 적지 못해도 저장은 성공이다. 성장 탭이 같은 배지를 한 번 더 띄울 뿐이다
         */
        private suspend fun markBadgesShown(codes: Set<String>) {
            if (codes.isEmpty()) return
            try {
                shownBadges.rememberIfStarted(codes)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 화면에는 알리지 않는다
            }
        }
    }
