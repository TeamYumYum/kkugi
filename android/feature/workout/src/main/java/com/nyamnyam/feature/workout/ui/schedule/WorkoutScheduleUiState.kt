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
 * @property sheet 열린 시트나 대화상자. 없으면 null
 * @property moving 날짜 옮기기 모드의 대상. 이 모드에서는 주 이동·요일 칩으로 새 날짜를 고른다(플랜 S15P31E101-332 결정 8)
 * @property isSubmitting 예약·이동·삭제 요청을 보내는 중이다. 이때 새 쓰기는 무시한다(결정 10)
 * @property notice 쓰기 실패 안내. 갱신 실패 안내보다 먼저 보인다(결정 11)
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
    val sheet: ScheduleSheet? = null,
    val moving: MovingSchedule? = null,
    val isSubmitting: Boolean = false,
    val notice: ScheduleNotice? = null,
) {
    /** 고른 날짜의 목록. 아직 그 날짜를 읽지 못했으면 비어 있다 */
    val visibleItems: List<ScheduleItem> get() = if (itemsDate == selectedDate) items else emptyList()

    /** 고른 날짜의 목록을 아직 읽지 못했다 */
    val isDateLoading: Boolean get() = itemsDate != selectedDate

    /** 새 일정은 오늘 이후에만 만든다(D49). 옮기기 모드에서는 끈다 */
    val canAdd: Boolean get() = moving == null && selectedDate >= today

    /** 원래 날짜가 아니고 받는 기간 안이면 옮길 수 있다(결정 8). 지난 날짜도 된다 */
    val canConfirmMove: Boolean
        get() = moving != null && !isSubmitting && selectedDate != moving.from && selectedDate in window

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
    val sessionClientId: String? = null,
) {
    /** 예정·미수행 일정만 옮기거나 지운다. 시작했거나 완료한 일정은 막는다(D48·D50, 플랜 S15P31E101-332 결정 5) */
    val canEdit: Boolean
        get() = status == ScheduleStatus.PLANNED || status == ScheduleStatus.MISSED

    /** 예정·미수행 일정만 시작할 수 있고, 루틴 사본이 있어야 한다 */
    val canStart: Boolean
        get() = routineName != null && (status == ScheduleStatus.PLANNED || status == ScheduleStatus.MISSED)
}

/** 일정 화면 위에 뜨는 시트와 대화상자 */
sealed interface ScheduleSheet {
    /** 줄을 눌러 연 선택지(날짜 옮기기·지우기). [date]는 그 일정의 예정일이다 */
    data class Edit(
        val item: ScheduleItem,
        val date: LocalDate,
    ) : ScheduleSheet

    /** 지우기 확인 대화상자 */
    data class DeleteConfirm(
        val item: ScheduleItem,
        val date: LocalDate,
    ) : ScheduleSheet

    /** [date]에 예약할 루틴 고르기. 루틴 사본이 비어 있으면 [routines]도 비어 있다 */
    data class Add(
        val date: LocalDate,
        val routines: List<RoutineOption>,
    ) : ScheduleSheet
}

data class RoutineOption(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val setCount: Int,
)

/** 옮기는 일정. [from]은 지금 예정일이다 */
data class MovingSchedule(
    val scheduleId: Long,
    val routineName: String?,
    val from: LocalDate,
)

/**
 * 쓰기 실패 안내(결정 11). OFFLINE은 연결 실패, INVALID_DATE는 WORKOUT_SCHEDULE_INVALID, ROUTINE_GONE은 예약의 루틴 없음,
 * SCHEDULE_GONE은 이동·삭제의 일정 없음, COMPLETED는 이미 완료(409, 사본의 서버 완료, 이 폰에서 시작함), FAILED는 그 밖이다.
 * CREATE_UNCONFIRMED는 예약의 연결 오류다. 응답만 잃었을 수 있어 새로고침으로 확인하게 한다(리뷰 F6)
 */
enum class ScheduleNotice { OFFLINE, CREATE_UNCONFIRMED, INVALID_DATE, ROUTINE_GONE, SCHEDULE_GONE, COMPLETED, FAILED }
