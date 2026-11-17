package com.nyamnyam.feature.meal.data

import java.math.BigDecimal

/** [photoRecognitionId]는 사진 식사에만 있다. 인식에 실패한 사진도 연결한다(Q-MEAL-18). */
data class MealSaveInput(
    val clientUuid: String,
    val clientRevision: Int,
    val eatenAt: String,
    val mealType: String,
    val items: List<MealSaveItem>,
    val photoRecognitionId: Long? = null,
    val fromLastMealCard: Boolean = false,
)

/**
 * [candidateRegionNo]와 [candidateRank]는 사진 인식 후보에서 온 항목에만 있고 함께 보낸다(S15P31E101-660).
 * 검색해 바꾼 후보도 같은 영역 번호와 순번으로 보낸다.
 */
data class MealSaveItem(
    val foodId: Long? = null,
    val grams: Int? = null,
    val foodName: String? = null,
    val candidateRegionNo: Int? = null,
    val candidateRank: Int? = null,
)

data class SavedMeal(
    val id: Long,
    val mealType: String,
    val foodNames: List<String>,
    val totalKcal: BigDecimal,
    val newBadges: List<EarnedBadge> = emptyList(),
)

/** 이번 저장에서 받은 배지다. 표시명과 설명은 서버가 준 값을 쓴다. */
data class EarnedBadge(
    val code: String,
    val name: String,
    val description: String,
    val earnedAt: String,
)

interface MealSaveRepository {
    suspend fun save(input: MealSaveInput): SavedMeal
}
