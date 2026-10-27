package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.forGrams
import com.nyamnyam.feature.meal.ui.mealentry.validGrams
import java.time.LocalDate
import java.time.LocalDateTime

/** 수정 화면의 단계 */
enum class MealEditStatus {
    /** 식사를 서버에서 읽는 중 */
    LOADING,

    /** 읽지 못했다. 다시 시도할 수 있다 */
    LOAD_FAILED,

    /** 오늘 식사를 고치는 중 */
    EDITING,

    /** 지난 날짜의 식사다. 자정이 지나 바뀐 경우도 여기로 온다. 읽기만 한다(REQ-MEAL-09) */
    LOCKED,

    /** 없거나 이미 지운 식사다 */
    GONE,
}

/**
 * 고치는 음식 하나.
 *
 * @property foodId 음식 목록의 음식 ID. 직접 입력한 음식이면 null이다
 * @property candidateRank 사진 인식 후보에서 온 항목의 순번. 항목 순서가 바뀌어도 이 항목과 함께 다시 보낸다
 * @property gramsInput 목록 음식의 양 입력 그대로. 직접 입력이면 null이다
 * @property savedGrams 저장되어 있던 양. 새로 담은 음식이나 직접 입력이면 null이다
 * @property savedNutrition 서버가 [savedGrams]로 계산해 반올림한 영양. 100g당 값으로 되돌려 계산하지 않는다(Q-MEAL-19)
 * @property nutritionPer100g 검색에서 새로 담은 음식의 100g당 영양. 이 값이 있을 때만 양을 바꾼 영양을 미리 계산한다
 */
data class MealEditItem(
    val key: String,
    val foodId: Long?,
    val name: String,
    val candidateRank: Int? = null,
    val gramsInput: String? = null,
    val savedGrams: Int? = null,
    val savedNutrition: MealNutrition? = null,
    val nutritionPer100g: MealNutrition? = null,
) {
    val isDirect: Boolean get() = foodId == null

    val hasInvalidGrams: Boolean get() = !isDirect && validGrams(gramsInput.orEmpty()) == null

    /** 저장된 양을 바꿔서, 저장하면 서버가 영양을 다시 계산하는 항목 */
    val needsRecalculation: Boolean get() = savedGrams != null && validGrams(gramsInput.orEmpty()) != savedGrams

    /** 화면에 보여 줄 영양. 직접 입력이거나 저장 전에는 알 수 없으면 null이다 */
    val shownNutrition: MealNutrition?
        get() =
            when {
                isDirect -> null
                nutritionPer100g != null -> validGrams(gramsInput.orEmpty())?.let(nutritionPer100g::forGrams)
                needsRecalculation -> null
                else -> savedNutrition
            }
}

/**
 * [MealEditScreen]이 그리는 상태. 초안은 ViewModel에만 있어 화면을 돌려도 남고, 기기에는 보관하지 않는다(ADR-0023).
 *
 * @property mealDate 식사한 한국 날짜. 시각만 고칠 수 있고 날짜는 바꾸지 않는다
 * @property saveError 저장 실패 안내. 초안은 그대로 두며 회원이 다시 누를 때만 다시 보낸다
 * @property isSearching 수정 화면 안에서 음식 검색을 열었는지
 * @property saved 서버가 수정을 받아들였다. 이때만 화면을 닫는다
 */
data class MealEditUiState(
    val status: MealEditStatus = MealEditStatus.LOADING,
    val items: List<MealEditItem> = emptyList(),
    val directNameInput: String = "",
    val mealType: MealType = MealType.SNACK,
    val mealDate: LocalDate? = null,
    val timeInput: String = "",
    val loadFailedByNetwork: Boolean = false,
    val showErrors: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val isSearching: Boolean = false,
    val showDiscardConfirm: Boolean = false,
    val saved: Boolean = false,
    val original: MealEditSnapshot? = null,
) {
    /** 불러온 뒤 바뀐 것이 있는지. 아직 담지 않은 직접 입력 이름도 바뀐 것으로 본다 */
    val isDirty: Boolean get() = original != null && (snapshot() != original || directNameInput.isNotBlank())

    val hasInvalidGrams: Boolean get() = items.any { it.hasInvalidGrams }

    fun snapshot() =
        MealEditSnapshot(
            items = items.map { MealEditSnapshot.Item(it.foodId, it.name, it.gramsInput, it.candidateRank) },
            mealType = mealType,
            timeInput = timeInput,
        )
}

/** 바뀜 여부를 판단하려고 불러온 직후의 초안을 남긴 것. 화면용 키는 빼고 비교한다 */
data class MealEditSnapshot(
    val items: List<Item>,
    val mealType: MealType,
    val timeInput: String,
) {
    data class Item(
        val foodId: Long?,
        val name: String,
        val gramsInput: String?,
        val candidateRank: Int?,
    )
}

/** 불러온 식사의 시각. 시각 입력을 바꾸지 않았으면 초 단위까지 원래 값을 다시 보낸다 */
internal data class LoadedMeal(
    val mealId: Long,
    val eatenAt: LocalDateTime,
)
