package com.nyamnyam.feature.meal.ui.mealphoto

import com.nyamnyam.feature.meal.data.SavedMeal
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.validGrams
import java.time.LocalDate

/** 사진 식사 저장 실패의 갈래(API 규약 11장의 코드 기준). 화면이 문구를 고른다. */
enum class PhotoMealSaveError {
    NETWORK,

    /** `MEAL_EATEN_AT_OUT_OF_RANGE`, `MEAL_PAST_DAY_LOCKED` */
    TIME,

    /** `MEAL_PHOTO_RECOGNITION_CONFLICT`. 이 인식은 다른 식사가 이미 썼다. 다시 시도해도 같다 */
    ALREADY_SAVED,

    /** `MEAL_ITEM_REQUIRED` */
    NO_ITEMS,

    /** `INVALID_INPUT`. 제공하지 않게 된 음식 ID도 여기에 든다 */
    INVALID,

    /** `MEMBER_NOT_ONBOARDED` */
    NOT_ONBOARDED,
    OTHER,
}

/**
 * [MealPhotoConfirmScreen]이 그리는 상태. 초안은 ViewModel 메모리에만 있어 화면을 돌려도 남고, 기기에는 보관하지 않는다(ADR-0023).
 *
 * @property recognitionId 저장 요청에 보낼 사진 인식 ID. 확인을 시작하기 전에는 null이다
 * @property recognized 인식에 성공했는지. 실패면 후보 없이 검색·직접 입력으로 담는다
 * @property foods 담은 음식. 후보에서 온 항목은 `candidateRank`가 있다
 * @property isSearching 화면 안에서 음식 검색을 열었는지
 * @property replacingKey 검색이 이 항목을 바꾸려고 열렸으면 그 키. 더하려고 열렸으면 null이다
 * @property saveError 저장 실패. 초안은 그대로 두고 회원이 다시 누를 때만 다시 보낸다
 * @property savedMeal 서버가 저장을 받아들였다. 이때만 완료 화면을 보인다
 */
data class MealPhotoConfirmUiState(
    val recognitionId: Long? = null,
    val recognized: Boolean = false,
    val foods: List<MealEntryFood> = emptyList(),
    val directNameInput: String = "",
    val mealType: MealType = MealType.SNACK,
    val mealDate: LocalDate? = null,
    val timeInput: String = "",
    val showErrors: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: PhotoMealSaveError? = null,
    val isSearching: Boolean = false,
    val replacingKey: String? = null,
    val showDiscardConfirm: Boolean = false,
    val savedMeal: SavedMeal? = null,
) {
    val isStarted: Boolean get() = recognitionId != null

    val hasInvalidGrams: Boolean get() = foods.any { it.catalogId != null && validGrams(it.gramsInput.orEmpty()) == null }
}
