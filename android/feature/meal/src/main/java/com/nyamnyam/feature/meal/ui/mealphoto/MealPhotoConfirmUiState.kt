package com.nyamnyam.feature.meal.ui.mealphoto

import androidx.compose.ui.geometry.Rect
import com.nyamnyam.feature.meal.data.RecognizedRegion
import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.ui.mealentry.MealCandidateOption
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealPhotoDetection
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.totalNutrition
import java.math.BigDecimal
import java.time.LocalDate

/** 사진 식사 저장 실패의 갈래(API 규약 11장의 코드 기준). 화면이 문구를 고른다. */
enum class PhotoMealSaveError {
    NETWORK,

    /** `MEAL_EATEN_AT_OUT_OF_RANGE`, `MEAL_PAST_DAY_LOCKED`, 보내기 전에 막힌 미래 시각 */
    TIME,

    /** `MEAL_PHOTO_RECOGNITION_CONFLICT`. 이 인식은 다른 식사가 이미 썼다. 다시 시도해도 같다 */
    ALREADY_SAVED,

    /** `MEAL_ALREADY_DELETED`. 다른 기기에서 이 식사를 지웠다. 같은 식사로는 다시 저장되지 않는다(meal.md 7장) */
    DELETED,

    /** `MEAL_ITEM_REQUIRED`, 보내기 전에 막힌 빈 목록 */
    NO_ITEMS,

    /** `INVALID_INPUT`. 제공하지 않게 된 음식 ID와 보내기 전에 막힌 잘못된 양도 여기에 든다 */
    INVALID,

    /** `MEMBER_NOT_ONBOARDED` */
    NOT_ONBOARDED,
    OTHER,
}

/**
 * 사진 식사 확인(M3·M4·M5·M6)이 그리는 상태. 초안은 ViewModel 메모리에만 있어 화면을 돌려도 남고, 기기에는 보관하지 않는다(ADR-0023).
 *
 * @property recognitionId 저장 요청에 보낼 사진 인식 ID. 확인을 시작하기 전에는 null이다
 * @property recognized 인식에 성공했는지. 실패면 후보 없이 검색으로 담는다
 * @property regions 인식한 영역과 영역별 대안 후보. 음식 시트의 후보 목록이 쓴다. 인식에 실패했으면 비어 있다
 * @property foods 담은 음식. 영역마다 1순위로 시작하고, 후보에서 온 항목은 `candidateRegionNo`와 `candidateRank`가 있다
 * @property isSearching 화면 안에서 M5(다른 음식 찾기)를 열었는지
 * @property replacingKey M5가 이 항목을 바꾸려고 열렸으면 그 키. 더하려고 열렸으면 null이다
 * @property saveError 저장 실패. 초안은 그대로 두고 회원이 다시 누를 때만 다시 보낸다
 * @property savedMeal 서버가 저장을 받아들였다. 화면은 완료 화면 없이 곧바로 떠난다
 * @property isLeaveConfirming 응답을 받지 못한 저장이 있는데 뒤로 가기를 눌러, 이미 저장됐을 수 있다고 묻는 중인지
 * @property todayKcal 오늘 이미 먹은 칼로리. 읽지 못했으면 null이다
 * @property targetKcal 오늘 목표 칼로리. 목표가 없거나 읽지 못했으면 null이다
 */
data class MealPhotoConfirmUiState(
    val recognitionId: Long? = null,
    val recognized: Boolean = false,
    val regions: List<RecognizedRegion> = emptyList(),
    val foods: List<MealEntryFood> = emptyList(),
    val mealType: MealType = MealType.SNACK,
    val mealDate: LocalDate? = null,
    val timeInput: String = "",
    val showErrors: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: PhotoMealSaveError? = null,
    val isSearching: Boolean = false,
    val replacingKey: String? = null,
    val savedMeal: SavedMeal? = null,
    val isLeaveConfirming: Boolean = false,
    val todayKcal: BigDecimal? = null,
    val targetKcal: BigDecimal? = null,
) {
    val isStarted: Boolean get() = recognitionId != null

    val hasInvalidGrams: Boolean get() = foods.any { it.catalogId != null && it.grams == null }

    val totalNutrition: MealNutrition get() = foods.totalNutrition()

    /**
     * 사진 위에 그릴 탐지 상자. 영역 상자가 있고 행이 남아 있는 것만이며, 행 차례대로 1부터 번호를 붙인다.
     * 행을 빼면 그 상자도 사라지고 뒤 번호가 당겨진다. 고른 상자는 음식 시트를 여는 확인 화면이 정한다.
     */
    internal val detections: List<MealPhotoDetection>
        get() =
            foods
                .mapNotNull { food -> regionOf(food)?.box?.let { food to it } }
                .mapIndexed { index, (food, box) ->
                    MealPhotoDetection(
                        key = food.key,
                        number = index + 1,
                        label = food.name,
                        bounds = Rect(box.x, box.y, box.x + box.width, box.y + box.height),
                    )
                }

    /** [food]가 온 영역. 후보에서 오지 않은 항목이면 null이다 */
    fun regionOf(food: MealEntryFood): RecognizedRegion? = regions.firstOrNull { it.regionNo == food.candidateRegionNo }

    /** 음식 시트의 후보 목록. [food]가 온 영역의 후보이며, 후보에서 오지 않은 항목이면 비어 있다 */
    fun candidatesOf(food: MealEntryFood): List<MealCandidateOption> =
        regionOf(food)?.candidates.orEmpty().map { candidate ->
            MealCandidateOption(
                rank = candidate.rank,
                name = candidate.name,
                catalogId = candidate.foodId,
                nutritionPer100g =
                    candidate.nutritionPer100g.let { MealNutrition(it.kcal, it.carbohydrateG, it.proteinG, it.fatG) },
                grams = candidate.grams.takeIf { candidate.listed },
            )
        }
}
