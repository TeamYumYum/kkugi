package com.nyamnyam.feature.meal.ui.mealedit

import com.nyamnyam.feature.meal.ui.mealentry.MealCandidateOption
import com.nyamnyam.feature.meal.ui.mealentry.MealEntryFood
import com.nyamnyam.feature.meal.ui.mealentry.MealNutrition
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.validGrams
import java.math.BigDecimal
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

    /** 지난 날짜의 식사다. 자정이 지나 바뀐 경우도 여기로 온다. 고칠 수 없다(REQ-MEAL-09) */
    LOCKED,

    /** 없거나 이미 지운 식사다 */
    GONE,
}

/**
 * 고치는 음식 하나.
 *
 * @property foodId 음식 목록의 음식 ID. 목록에 없는 음식(이름만으로 저장된 음식)이면 null이다
 * @property candidateRegionNo 사진 인식 후보에서 온 항목의 영역 번호. [candidateRank]와 함께 다시 보낸다
 * @property candidateRank 사진 인식 후보에서 온 항목의 영역 안 순번. 항목 순서가 바뀌어도 이 항목과 함께 다시 보낸다
 * @property gramsInput 목록 음식의 양. 목록에 없는 음식이면 null이다
 * @property nutritionPer100g 화면의 kcal을 계산하는 100g당 영양. 저장된 음식은 저장 당시 영양을 저장 당시 양으로 나눈 값이고,
 *   검색에서 처음 담은 음식은 현재 목록의 값이다. 저장하면 서버가 다시 계산한다. 목록에 없는 음식이면 null이다
 * @property baseGrams 인분의 기준 중량. 이 항목이 온 인식 후보의 `grams`이며, 후보가 아니거나 읽지 못했으면 null이다
 */
data class MealEditItem(
    val key: String,
    val foodId: Long?,
    val name: String,
    val candidateRegionNo: Int? = null,
    val candidateRank: Int? = null,
    val gramsInput: String? = null,
    val nutritionPer100g: MealNutrition? = null,
    val baseGrams: Int? = null,
) {
    val isDirect: Boolean get() = foodId == null

    /** 이 항목이 온 후보의 (영역 번호, 순번). 후보에서 오지 않았으면 null이다 */
    val candidate: Pair<Int, Int>?
        get() = candidateRegionNo?.let { regionNo -> candidateRank?.let { rank -> regionNo to rank } }

    val hasInvalidGrams: Boolean get() = !isDirect && validGrams(gramsInput.orEmpty()) == null

    /** M3 배치(`MealConfirmScreen`)가 그리는 모양 */
    fun toEntryFood(): MealEntryFood =
        MealEntryFood(
            key = key,
            catalogId = foodId,
            name = name,
            nutritionPer100g = nutritionPer100g ?: MealNutrition.ZERO,
            gramsInput = gramsInput,
            candidateRegionNo = candidateRegionNo,
            candidateRank = candidateRank,
            baseGrams = baseGrams,
        )
}

/**
 * 식사 사진. 바이트는 메모리에만 둔다(ADR-0023). 받는 중이거나 받지 못했으면 [bytes]가 null이고 모눈 바탕만 보인다.
 * 바이트 배열은 내용으로 비교하지 않으므로 데이터 클래스로 만들지 않는다.
 */
class MealEditPhoto(
    val bytes: ByteArray? = null,
)

/**
 * 수정 화면이 그리는 상태. 초안은 ViewModel에만 있어 화면을 돌려도 남고, 기기에는 보관하지 않는다(ADR-0023).
 *
 * @property mealDate 식사한 한국 날짜. 시각만 고칠 수 있고 날짜는 바꾸지 않는다
 * @property saveError 저장 실패 안내. 초안은 그대로 두며 회원이 다시 누를 때만 다시 보낸다
 * @property isSearching 수정 화면 안에서 M5(음식 검색)를 열었는지
 * @property replacingKey M5가 이 항목을 바꾸려고 열렸으면 그 키. 더하려고 열렸으면 null이다
 * @property photo 식사 사진. 사진 없이 기록한 식사이거나 상세를 읽지 못했으면 null이다
 * @property todayKcalWithoutMeal 이 식사를 뺀 오늘 먹은 칼로리. 읽지 못했으면 null이다
 * @property targetKcal 오늘 목표 칼로리. 목표가 없거나 읽지 못했으면 null이다
 * @property saved 서버가 수정을 받아들였다. 이때만 화면을 닫는다
 * @property candidateOptions 사진 인식 영역 번호별 후보. 음식 시트의 후보 목록이 쓴다. 상세를 읽지 못했거나 사진 식사가 아니면 비어 있다
 */
data class MealEditUiState(
    val status: MealEditStatus = MealEditStatus.LOADING,
    val items: List<MealEditItem> = emptyList(),
    val mealType: MealType = MealType.SNACK,
    val mealDate: LocalDate? = null,
    val timeInput: String = "",
    val loadFailedByNetwork: Boolean = false,
    val isSaving: Boolean = false,
    val saveError: String? = null,
    val isSearching: Boolean = false,
    val replacingKey: String? = null,
    val photo: MealEditPhoto? = null,
    val todayKcalWithoutMeal: BigDecimal? = null,
    val targetKcal: BigDecimal? = null,
    val saved: Boolean = false,
    val original: MealEditSnapshot? = null,
    val candidateOptions: Map<Int, List<MealCandidateOption>> = emptyMap(),
) {
    /** 불러온 뒤 바뀐 것이 있는지. 이때만 `저장하기`가 켜진다 */
    val isDirty: Boolean get() = original != null && snapshot() != original

    val hasInvalidGrams: Boolean get() = items.any { it.hasInvalidGrams }

    val foods: List<MealEntryFood> get() = items.map { it.toEntryFood() }

    /** 음식 시트의 후보 목록. [food]가 온 영역의 후보이며, 후보에서 오지 않은 항목이면 비어 있다 */
    fun candidatesOf(food: MealEntryFood): List<MealCandidateOption> = food.candidateRegionNo?.let { candidateOptions[it] }.orEmpty()

    fun snapshot() =
        MealEditSnapshot(
            items = items.map { MealEditSnapshot.Item(it.foodId, it.name, it.gramsInput, it.candidateRegionNo, it.candidateRank) },
            mealType = mealType,
            timeInput = timeInput,
        )
}

/** 바뀜 여부를 판단하려고 불러온 직후의 초안을 남긴 것. 화면용 키와 계산용 값은 빼고 비교한다 */
data class MealEditSnapshot(
    val items: List<Item>,
    val mealType: MealType,
    val timeInput: String,
) {
    data class Item(
        val foodId: Long?,
        val name: String,
        val gramsInput: String?,
        val candidateRegionNo: Int?,
        val candidateRank: Int?,
    )
}

/**
 * 불러온 식사의 시각과 버전. 시각 입력을 바꾸지 않았으면 초 단위까지 원래 값을 다시 보낸다.
 *
 * @property version 불러온 식사의 행 버전. 저장할 때 `If-Match`로 보낸다
 */
internal data class LoadedMeal(
    val mealId: Long,
    val eatenAt: LocalDateTime,
    val version: Long,
)
