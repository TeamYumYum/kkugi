package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import java.time.LocalDate

/**
 * [WorkoutScheduleScreen]이 그리는 불변 상태. 날짜는 한국 날짜다.
 *
 * @property weekStart 보이는 주의 월요일
 * @property window 폰이 받아 두는 일정 기간. 주 이동은 이 기간에 걸친 주까지만 된다(플랜 결정 4, Q2)
 * @property items [itemsDate]의 일정. 예정일·일정 ID 오름차순이다. 화면은 [visibleItems]만 그린다
 * @property itemsDate [items]를 읽은 날짜. 날짜를 바꾼 직후에는 [selectedDate]와 달라 이전 날짜의 목록을 보이지 않는다(리뷰 D)
 * @property refreshFailed 진입·수동 갱신이 실패했다. 받아 둔 사본으로 보인다(D32)
 */
data class WorkoutScheduleUiState(
    val today: LocalDate,
    val weekStart: LocalDate,
    val selectedDate: LocalDate,
    val window: ClosedRange<LocalDate>,
    val items: List<ScheduleItem> = emptyList(),
    val itemsDate: LocalDate? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false,
) {
    /** 고른 날짜의 목록. 아직 그 날짜를 읽지 못했으면 비어 있다 */
    val visibleItems: List<ScheduleItem> get() = if (itemsDate == selectedDate) items else emptyList()

    /** 고른 날짜의 목록을 아직 읽지 못했다 */
    val isDateLoading: Boolean get() = itemsDate != selectedDate

    val canGoPrevious: Boolean get() = weekStart > window.start
    val canGoNext: Boolean get() = weekStart.plusDays(DAYS_IN_WEEK - 1) < window.endInclusive

    /** 보이는 주의 7일. 받는 기간 밖의 날짜도 보이며 그 날짜는 비어 있다 */
    val weekDates: List<LocalDate> get() = (0 until DAYS_IN_WEEK).map { weekStart.plusDays(it) }

    companion object {
        const val DAYS_IN_WEEK = 7L
    }
}

/**
 * 일정 한 줄.
 *
 * @property routineName 루틴 이름. 루틴 사본에 없고 이 폰의 기록에도 없으면 null이다(D50)
 * @property performedOn 이 폰에서 이 일정으로 수행한 기록의 종료 날짜. 예정일과 실제 수행일을 구분해 보인다(REQ-WORKOUT-03)
 */
data class ScheduleItem(
    val scheduleId: Long,
    val routineName: String?,
    val exerciseCount: Int,
    val setCount: Int,
    val status: ScheduleStatus,
    val performedOn: LocalDate?,
) {
    /** 예정·미수행 일정만 시작할 수 있고, 루틴 사본이 있어야 한다 */
    val canStart: Boolean
        get() = routineName != null && (status == ScheduleStatus.PLANNED || status == ScheduleStatus.MISSED)
}
