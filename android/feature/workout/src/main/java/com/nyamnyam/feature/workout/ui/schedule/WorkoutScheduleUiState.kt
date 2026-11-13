package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import java.time.LocalDate
import java.time.YearMonth

/**
 * [GWorkoutScheduleScreen]이 그리는 불변 상태(시안 W22b 한 달 일정, W23·W24·W25 시트). 날짜는 한국 날짜다.
 *
 * @property month 보이는 달
 * @property window 폰이 받아 두는 일정 기간. 달 이동은 이 기간에 걸친 달까지만 된다(플랜 결정 4, Q2)
 * @property marks 보이는 달의 날짜별 일정 상태. 날짜 아래 점으로 그린다(분홍 점 완료, 분홍 테두리 예정, 회색 점 하지 않음).
 * 분홍 점은 그날 한 운동이라 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록도 실제로 한 날에 하나씩이다. 다른 날 한 일정은 예정일에 점이 없다
 * @property items [itemsDate]의 일정. 예정일·일정 ID 오름차순이다. 화면은 [visibleItems]만 그린다
 * @property records [itemsDate]에 따로 보이는 기록. 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록이며 일정 줄 아래에 보인다.
 * 폰 기록과 받을 수 있는 서버 기록이며, 읽지 못하면 비어 있다
 * @property itemsDate [items]를 읽은 날짜. 날짜를 바꾼 직후에는 [selectedDate]와 달라 이전 날짜의 목록을 보이지 않는다(리뷰 D)
 * @property refreshFailed 진입·수동 갱신이 실패했다. 받아 둔 사본으로 보인다(D32)
 * @property sheet 열린 시트나 대화상자. 없으면 null
 * @property isSubmitting 예약·이동·삭제 요청을 보내는 중이다. 이때 새 쓰기는 무시한다(결정 10)
 * @property notice 쓰기 실패 안내. 갱신 실패 안내보다 먼저 보인다(결정 11)
 * @property active 이 폰의 진행 중 세션. 다른 일정을 시작하려 하면 W27을 띄운다
 */
data class WorkoutScheduleUiState(
    val today: LocalDate,
    val month: YearMonth,
    val selectedDate: LocalDate,
    val window: ClosedRange<LocalDate>,
    val marks: Map<LocalDate, List<ScheduleStatus>> = emptyMap(),
    val items: List<ScheduleItem> = emptyList(),
    val records: List<DayRecord> = emptyList(),
    val itemsDate: LocalDate? = null,
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false,
    val sheet: ScheduleSheet? = null,
    val isSubmitting: Boolean = false,
    val notice: ScheduleNotice? = null,
    val active: TodayTile.Active? = null,
) {
    /** 고른 날짜의 목록. 아직 그 날짜를 읽지 못했으면 비어 있다 */
    val visibleItems: List<ScheduleItem> get() = if (itemsDate == selectedDate) items else emptyList()

    /** 고른 날짜에 따로 보이는 기록. 아직 그 날짜를 읽지 못했으면 비어 있다 */
    val visibleRecords: List<DayRecord> get() = if (itemsDate == selectedDate) records else emptyList()

    /** 고른 날짜의 목록을 아직 읽지 못했다 */
    val isDateLoading: Boolean get() = itemsDate != selectedDate

    /** 새 일정은 오늘 이후에만 넣는다(D49) */
    val canAdd: Boolean get() = selectedDate >= today

    val canGoPrevious: Boolean get() = month > YearMonth.from(window.start)
    val canGoNext: Boolean get() = month < YearMonth.from(window.endInclusive)

    /** 날짜 옮기기 시트에서 고른 날로 옮길 수 있다. 원래 날짜가 아니고 오늘 이후이며 받는 기간 안이다(D49, 결정 8) */
    val canConfirmMove: Boolean
        get() {
            val move = sheet as? ScheduleSheet.Move ?: return false
            val target = move.selected ?: return false
            return !isSubmitting && target != move.from && target >= today && target in window
        }
}

/**
 * 일정 한 줄.
 *
 * @property routineName 루틴 이름. 루틴 사본에 없고 이 폰의 기록에도 없으면 null이다(D50)
 * @property performedOn 이 일정으로 수행한 기록의 종료 날짜. 이 폰 세션이나 서버가 연결한 완료 기록으로 안다. 예정일과 실제 수행일을 구분해 보인다(REQ-WORKOUT-03)
 * @property sessionClientId 이 일정으로 수행한 기록의 세션 ID. 끝낸 일정 줄을 누르면 그 기록 상세를 연다
 * @property routineId 일정의 루틴. 같은 날 이미 있는 루틴을 W23에 표시한다
 * @property sessionServerId 그 기록의 서버 세션 ID. 서버에만 있는 기록이면 상세를 서버에서 읽는다
 * @property completedSessionId 서버가 연결한 완료 세션의 서버 ID. 이 폰에 세션이 없으면 받은 기록에서 [performedOn]을 찾는다
 */
data class ScheduleItem(
    val scheduleId: Long,
    val routineName: String?,
    val exerciseCount: Int,
    val setCount: Int,
    val status: ScheduleStatus,
    val performedOn: LocalDate?,
    val sessionClientId: String? = null,
    val routineId: Long? = null,
    val sessionServerId: Long? = null,
    val completedSessionId: Long? = null,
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
    /**
     * 줄을 눌러 연 시트. [date]는 그 일정의 예정일이다. 하지 않은 지난 일정이면 W24(늦게 시작·옮기기), 오늘 일정이면 W24c(시작·옮기기·지우기),
     * 앞으로의 일정이면 W24b(옮기기·지우기, 시작 없음)다
     */
    data class Edit(
        val item: ScheduleItem,
        val date: LocalDate,
    ) : ScheduleSheet

    /** 지우기 확인 대화상자 */
    data class DeleteConfirm(
        val item: ScheduleItem,
        val date: LocalDate,
    ) : ScheduleSheet

    /**
     * W23 [date]에 넣을 루틴 고르기. 루틴 사본이 비어 있으면 [routines]도 비어 있다.
     *
     * @property existing 그날 이미 있는 루틴 ID. "이미 있어요"를 붙이지만 막지는 않는다(Q-WORKOUT-01)
     * @property selected 고른 루틴. 고르기 전에는 넣기 단추가 꺼진다
     */
    data class Add(
        val date: LocalDate,
        val routines: List<RoutineOption>,
        val existing: Set<Long> = emptySet(),
        val selected: Long? = null,
    ) : ScheduleSheet

    /**
     * W25 일정 날짜 옮기기. 이번 주 월요일부터 [MOVE_WEEKS]주를 보이고 오늘 이전은 막는다.
     *
     * @property from 지금 예정일
     * @property busy 다른 일정이 있는 날. 분홍 테두리 점으로 보인다
     * @property selected 고른 새 날짜. 고르기 전에는 옮기기 단추가 꺼진다
     */
    data class Move(
        val item: ScheduleItem,
        val from: LocalDate,
        val busy: Set<LocalDate> = emptySet(),
        val selected: LocalDate? = null,
    ) : ScheduleSheet
}

data class RoutineOption(
    val id: Long,
    val name: String,
    val exerciseCount: Int,
    val setCount: Int,
)

/**
 * 쓰기 실패 안내(결정 11). OFFLINE은 연결 실패, INVALID_DATE는 WORKOUT_SCHEDULE_INVALID, ROUTINE_GONE은 예약의 루틴 없음,
 * SCHEDULE_GONE은 이동·삭제의 일정 없음, COMPLETED는 이미 완료(409, 사본의 서버 완료, 이 폰에서 시작함), FAILED는 그 밖이다.
 * CREATE_UNCONFIRMED는 예약의 연결 오류다. 응답만 잃었을 수 있어 새로고침으로 확인하게 한다(리뷰 F6)
 */
enum class ScheduleNotice { OFFLINE, CREATE_UNCONFIRMED, INVALID_DATE, ROUTINE_GONE, SCHEDULE_GONE, COMPLETED, FAILED }

/** 날짜 옮기기 시트가 보이는 기간: 이번 주 월요일부터 4주(시안 W25. 끝은 요구사항에 없어 시안대로 둔다, 확인 필요) */
internal const val MOVE_WEEKS = 4L
