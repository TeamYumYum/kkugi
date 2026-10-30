package com.nyamnyam.feature.meal.ui.mealhome

import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.data.model.MealSummary
import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * [MealHomeScreen]이 그리는 불변 상태(플랜 S15P31E101-249).
 *
 * @property today 한국 시간 오늘. 이보다 뒤의 날짜는 고를 수 없다(D3)
 * @property selectedDate 지금 보는 날짜
 * @property day [selectedDate]의 목록과 하루 합계. 아직 받지 못했거나 처음 불러오기에 실패했으면 null이다
 * @property isLoading 보여 줄 값 없이 불러오는 중(D6)
 * @property failure 보여 줄 값 없이 불러오기에 실패한 이유. 값이 있는 채로 실패하면 값을 두고 [MealHomeEvent.RefreshFailed]로 알린다
 * @property isOffline 마지막 불러오기가 연결 실패(`ApiException.NETWORK`)로 끝났다. 다른 오류는 오프라인으로 보지 않는다(플랜 S15P31E101-402 D1)
 */
data class MealHomeUiState(
    val today: LocalDate,
    val selectedDate: LocalDate = today,
    val day: DailyMeals? = null,
    val isLoading: Boolean = false,
    val failure: MealHomeFailure? = null,
    val isOffline: Boolean = false,
) {
    val isToday: Boolean get() = selectedDate == today

    /** "기록하기"를 비활성 모양으로 그릴지. 누름은 받되 검색으로 가지 않고 이유를 알린다(REQ-MEAL-13, ADR-0023) */
    val isRecordUnavailable: Boolean get() = isOffline

    /** [selectedDate]가 들어 있는 주(월요일부터 일요일까지) */
    val week: List<LocalDate>
        get() {
            val monday = selectedDate.minusDays((selectedDate.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
            return (0L until DAYS_IN_WEEK).map { monday.plusDays(it) }
        }

    /** 다음 주로 갈 수 있는지. 오늘이 든 주면 다음 주는 모두 미래라 갈 수 없다 */
    val canGoNextWeek: Boolean get() = week.last() < today

    /** 끼니별 묶음. 묶음 순서는 그 끼니의 첫 식사 시각 순이고, 묶음 안은 시각 오름차순이다(D9) */
    val groups: List<MealGroup>
        get() =
            day
                ?.meals
                .orEmpty()
                .groupBy { it.mealType }
                .map { (type, meals) -> MealGroup(type, meals, meals.fold(BigDecimal.ZERO) { sum, meal -> sum + meal.nutrition.kcal }) }

    private companion object {
        const val DAYS_IN_WEEK = 7L
    }
}

/**
 * 같은 식사 구분의 식사 묶음.
 *
 * @property mealType 식사 구분 이름(`BREAKFAST` 등)
 * @property kcal 묶음 안 식사 칼로리의 합
 */
data class MealGroup(
    val mealType: String,
    val meals: List<MealSummary>,
    val kcal: BigDecimal,
)

/** 불러오기 실패 이유. 연결 실패(`ApiException.NETWORK`)만 따로 안내한다 */
enum class MealHomeFailure { NETWORK, OTHER }

/** 화면이 한 번만 처리하는 일. [MealHomeViewModel.events]로 나간다 */
sealed interface MealHomeEvent {
    /** 보이는 목록을 다시 부르다 실패했다. 목록은 그대로 두고 스낵바와 다시 시도로 알린다(규격 6.4) */
    data class RefreshFailed(
        val reason: MealHomeFailure,
    ) : MealHomeEvent

    /** "기록하기"를 눌렀고 기록할 수 있다. :app이 음식 검색으로 보낸다 */
    data object NavigateToSearch : MealHomeEvent

    /** 오프라인에서 "기록하기"를 눌렀다. 검색으로 가지 않고 인터넷에 연결되면 기록할 수 있다고 알린다(REQ-MEAL-13) */
    data object RecordUnavailable : MealHomeEvent
}
