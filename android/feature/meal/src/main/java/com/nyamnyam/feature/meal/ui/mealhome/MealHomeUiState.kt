package com.nyamnyam.feature.meal.ui.mealhome

import com.nyamnyam.feature.meal.data.model.DailyMeals
import com.nyamnyam.feature.meal.ui.mealentry.MealType
import com.nyamnyam.feature.meal.ui.mealentry.defaultMealType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * [MealHomeScreen]이 그리는 불변 상태(M7 식사 목록, M9 연결 없음).
 *
 * @property today 한국 시간 오늘. 이보다 뒤의 날짜는 고를 수 없다(D3)
 * @property now 한국 시간 지금 시각. 오늘의 빈 끼니 칸([captureSlot])을 정한다
 * @property selectedDate 지금 보는 날짜
 * @property day [selectedDate]의 목록과 하루 합계. 아직 받지 못했거나 처음 불러오기에 실패했으면 null이다
 * @property isLoading 보여 줄 값 없이 불러오는 중(D6)
 * @property failure 보여 줄 값 없이 불러오기에 실패한 이유. 값이 있는 채로 실패하면 값을 그대로 둔다
 * @property isOffline 마지막 불러오기가 연결 실패(`ApiException.NETWORK`)로 끝났다. 이때 화면은 M9 배치다(플랜 S15P31E101-402 D1)
 * @property pendingPhotos M9의 "보관 중인 사진" 카드. 연결 없이 찍은 사진을 보관하지 않으므로(ADR-0023) 지금은 늘 null이다
 */
data class MealHomeUiState(
    val today: LocalDate,
    val now: LocalTime = LocalTime.MIDNIGHT,
    val selectedDate: LocalDate = today,
    val day: DailyMeals? = null,
    val isLoading: Boolean = false,
    val failure: MealHomeFailure? = null,
    val isOffline: Boolean = false,
    val pendingPhotos: MealPendingPhotos? = null,
    /** 식사 ID별 목록 사진 바이트. 받지 못한 식사는 없고, 화면은 그 자리에 기본 칸을 그린다. 메모리에만 둔다(ADR-0023) */
    val thumbnails: Map<Long, ByteArray> = emptyMap(),
) {
    val isToday: Boolean get() = selectedDate == today

    /** [selectedDate]가 들어 있는 주(월요일부터 일요일까지) */
    val week: List<LocalDate>
        get() {
            val monday = selectedDate.minusDays((selectedDate.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong())
            return (0L until DAYS_IN_WEEK).map { monday.plusDays(it) }
        }

    /** 다음 주로 갈 수 있는지. 오늘이 든 주면 다음 주는 모두 미래라 갈 수 없다 */
    val canGoNextWeek: Boolean get() = week.last() < today

    /**
     * "찍어서 기록하기" 칸의 끼니. 오늘을 보고 있고, 지금 시각의 기본 끼니를 아직 기록하지 않았을 때만 있다.
     * 목록을 아직 받지 못했으면 기록 여부를 모르므로 없다.
     */
    val captureSlot: MealType?
        get() {
            val meals = day?.takeIf { isToday && it.date == selectedDate }?.meals ?: return null
            val type = defaultMealType(now)
            return type.takeIf { meals.none { meal -> meal.mealType == type.name } }
        }

    private companion object {
        const val DAYS_IN_WEEK = 7L
    }
}

/**
 * 연결 없이 찍어 보관 중인 사진(M9). 데이터가 없어 화면은 이 값이 있을 때만 카드를 그린다.
 *
 * @property count 보관 중인 사진 수
 * @property takenAt 가장 최근 사진을 찍은 한국 시각
 * @property mealType 그 사진의 끼니 이름(`DINNER` 등)
 */
data class MealPendingPhotos(
    val count: Int,
    val takenAt: LocalTime,
    val mealType: String,
)

/** 불러오기 실패 이유. 연결 실패(`ApiException.NETWORK`)는 M9 배치로 보인다 */
enum class MealHomeFailure { NETWORK, OTHER }
