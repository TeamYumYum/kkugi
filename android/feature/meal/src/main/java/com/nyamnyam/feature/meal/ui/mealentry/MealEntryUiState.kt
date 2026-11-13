package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.data.model.Food
import java.math.BigDecimal
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 기록할 음식 하나.
 *
 * @property gramsInput 먹은 양(g). 음식 목록에 없는 음식(`catalogId == null`)은 양을 받지 않아 null이다
 * @property candidateRegionNo 사진 인식 후보에서 온 항목의 영역 번호. [candidateRank]와 함께 있고 저장 요청에 그대로 보낸다(S15P31E101-660)
 * @property candidateRank 사진 인식 후보에서 온 항목의 영역 안 순번. 사진 식사 확인(S15P31E101-262)에서만 쓰며 저장 요청에 그대로 보낸다
 * @property baseGrams 인분의 기준 중량(인식 후보의 `grams`). 검색으로 담았거나 바꾼 음식은 계약에 1인분 중량이 없어 null이다
 * @property review 사진 인식이 담은 행의 확인 표시. 회원이 고른 음식은 처음부터 null이라 아무 표시도 없다
 */
data class MealEntryFood(
    val key: String,
    val catalogId: Long?,
    val name: String,
    val nutritionPer100g: MealNutrition = MealNutrition.ZERO,
    val gramsInput: String? = if (catalogId == null) null else "100",
    val candidateRegionNo: Int? = null,
    val candidateRank: Int? = null,
    val baseGrams: Int? = null,
    val review: MealFoodReview? = null,
) {
    val nutrition: MealNutrition
        get() = grams?.let(nutritionPer100g::forGrams) ?: MealNutrition.ZERO

    /** 올바른 양(1~5000g). 없거나 잘못됐으면 null */
    val grams: Int? get() = validGrams(gramsInput.orEmpty())
}

/** 사진 인식이 담은 행의 확인 표시. 시트에서 `확인`을 누르면 [UNREAD]가 [CHECKED]로 바뀐다 */
enum class MealFoodReview {
    /** 아직 시트에서 확인하지 않았다. 이름 옆 빨간 점 */
    UNREAD,

    /** 시트에서 확인했다. 이름 옆 초록 체크 */
    CHECKED,
}

/**
 * 음식 시트의 후보 한 줄. 사진 인식 영역의 후보다.
 *
 * @property catalogId 음식 목록의 음식 ID. 목록에 없는 후보면 null이고, 고르면 그램 카드와 키패드가 꺼진다
 * @property grams 그 후보의 AI 추정 그램. 목록에 없는 후보면 null이다
 */
data class MealCandidateOption(
    val rank: Int,
    val name: String,
    val catalogId: Long?,
    val nutritionPer100g: MealNutrition,
    val grams: Int?,
)

/**
 * 음식 시트의 `확인`. 목록에는 이때만 반영된다.
 *
 * @property rank 시트에서 다른 후보를 골랐으면 그 순번. 고르지 않았으면 null이다
 * @property grams 목록 음식의 양. 영양 정보 없는 음식이면 null이다
 */
data class MealFoodChoice(
    val rank: Int?,
    val grams: Int?,
)

/** [food]가 온 영역의 후보 가운데 [food]와 같은 음식인 후보의 순번. 검색으로 바꾼 행은 순번을 지켜도 그 후보의 음식이 아니라 null이다 */
internal fun List<MealCandidateOption>.selectedRankOf(food: MealEntryFood): Int? =
    firstOrNull { it.rank == food.candidateRank && it.catalogId == food.catalogId && (it.catalogId != null || it.name == food.name) }?.rank

/**
 * 추천 음식 기록(홈의 마지막 끼니 추천) 화면 상태.
 *
 * @property isSearching 화면 안에서 M5(다른 음식 찾기)를 열었는지
 * @property replacingKey M5가 이 항목을 바꾸려고 열렸으면 그 키. 더하려고 열렸으면 null이다
 * @property todayKcal 오늘 이미 먹은 칼로리. 읽지 못했으면 null이다
 * @property targetKcal 오늘 목표 칼로리. 목표가 없거나 읽지 못했으면 null이다
 * @property savedMeal 서버가 저장을 받아들였다. 화면은 곧바로 떠난다
 */
data class MealEntryUiState(
    val foods: List<MealEntryFood>,
    val mealType: MealType,
    val mealDate: LocalDate,
    val timeInput: String,
    val showErrors: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val savedMeal: SavedMeal? = null,
    val isSearching: Boolean = false,
    val replacingKey: String? = null,
    val todayKcal: BigDecimal? = null,
    val targetKcal: BigDecimal? = null,
) {
    val totalNutrition: MealNutrition get() = foods.totalNutrition()
    val hasInvalidGrams: Boolean get() = foods.any { it.catalogId != null && it.grams == null }
}

data class MealEntryDraft(
    val foods: List<MealEntryFood>,
    val mealType: MealType,
    val eatenAt: LocalDateTime,
)

/** 담은 음식의 영양 합계 */
internal fun List<MealEntryFood>.totalNutrition(): MealNutrition = fold(MealNutrition.ZERO) { total, food -> total + food.nutrition }

/** 음식 목록 음식의 100g당 영양 */
internal fun Food.nutritionPer100g(): MealNutrition = MealNutrition(kcalPer100g, carbohydrateGPer100g, proteinGPer100g, fatGPer100g)

/**
 * [item]을 검색에서 고른 [food]로 바꾼다. 키와 후보 순번은 그대로 두어 서버가 "후보의 음식을 바꿨다"로 기록한다.
 * 먹은 양은 그대로이므로 올바른 양은 지키고, 없으면(목록 밖 음식) 100g으로 시작한다. 새 음식의 1인분 중량은 계약에 없어 지운다.
 */
internal fun replaceFood(
    item: MealEntryFood,
    food: Food,
): MealEntryFood =
    item.copy(
        catalogId = food.id,
        name = food.name,
        nutritionPer100g = food.nutritionPer100g(),
        gramsInput = item.grams?.toString() ?: DEFAULT_GRAMS,
        baseGrams = null,
    )

/** 검색에서 고른 음식을 정한 그램으로 담는다. 후보에 없던 음식이라 순번이 없다 */
internal fun addedFood(
    key: String,
    food: Food,
    grams: Int = 100,
): MealEntryFood =
    MealEntryFood(
        key = key,
        catalogId = food.id,
        name = food.name,
        nutritionPer100g = food.nutritionPer100g(),
        gramsInput = grams.toString(),
    )

private const val DEFAULT_GRAMS = "100"
