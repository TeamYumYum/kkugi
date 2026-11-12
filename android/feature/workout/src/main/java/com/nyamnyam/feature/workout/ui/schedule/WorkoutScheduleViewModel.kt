package com.nyamnyam.feature.workout.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutRecordRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import com.nyamnyam.feature.workout.data.model.status
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workouthome.activeTile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

/**
 * 한 달 일정(시안 W22b, REQ-WORKOUT-03·09, D03·D04·D07·D32·D48·D49). 진입 때 사본을 먼저 보이고 뒤에서 일정을 갱신한다.
 * 일정 상태는 일정 사본과 이 폰의 세션으로 계산한다(플랜 S15P31E101-119 결정 6). 의존성은 Repository 인터페이스만 받는다.
 * 넣기(W23)·옮기기(W25)·지우기는 온라인에서만 한다. 성공하면 Repository가 바꾼 사본을 다시 읽고, 실패하면 사본을 그대로 두고 안내한다(REQ-WORKOUT-20, 플랜 S15P31E101-332).
 * 끝낸 기록은 기록 Repository에서 보이는 달(과 앞뒤 달)을 한 번 읽어 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록을 점과 날짜 목록에 더한다.
 * 폰 기록과 받을 수 있는 서버 기록이며, 읽지 못해도 달력은 그대로 보인다.
 */
@HiltViewModel
class WorkoutScheduleViewModel internal constructor(
    private val scheduleRepository: WorkoutScheduleRepository,
    private val routineRepository: RoutineRepository,
    private val sessionRepository: WorkoutSessionRepository,
    private val recordRepository: WorkoutRecordRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        scheduleRepository: WorkoutScheduleRepository,
        routineRepository: RoutineRepository,
        sessionRepository: WorkoutSessionRepository,
        recordRepository: WorkoutRecordRepository,
    ) : this(scheduleRepository, routineRepository, sessionRepository, recordRepository, Clock.systemUTC())

    private val _uiState: MutableStateFlow<WorkoutScheduleUiState>
    val uiState: StateFlow<WorkoutScheduleUiState>

    // 날짜·달을 빠르게 바꿀 때 앞선 읽기가 늦게 끝나 다른 날짜의 목록을 덮지 않게 한다
    private var loadJob: Job? = null

    // 보이는 달(과 앞뒤 달)의 끝낸 기록. 날짜를 누를 때마다 서버를 부르지 않게 달마다 한 번 읽는다
    private var monthRecords: Pair<YearMonth, List<DayRecord>>? = null

    // 처음 ON_RESUME은 init의 읽기와 겹치므로 기록을 다시 받지 않는다
    private var resumedOnce = false

    init {
        val today = clock.scheduleToday()
        _uiState = MutableStateFlow(WorkoutScheduleUiState(today, YearMonth.from(today), today, scheduleWindow(today)))
        uiState = _uiState.asStateFlow()
        load()
        refresh()
    }

    /** 운동 화면에서 돌아오면 진행 중·완료 상태가 바뀌었을 수 있어 다시 읽는다. 그 사이 한국 자정이 지났으면 오늘과 기간도 바꾼다(리뷰 C) */
    fun onResume() {
        syncToday()
        // 운동을 끝내거나 기록 상세에서 돌아오면 기록이 바뀌었을 수 있다
        if (resumedOnce) monthRecords = null
        resumedOnce = true
        load()
    }

    fun onRefresh() {
        syncToday()
        monthRecords = null
        refresh()
    }

    /** 오늘이 바뀌었으면 오늘과 받는 기간을 다시 잡는다. 보고 있던 달과 날짜는 그대로 두고, 상태는 다음 읽기가 새 오늘로 계산한다 */
    private fun syncToday() {
        val today = clock.scheduleToday()
        _uiState.update { if (it.today == today) it else it.copy(today = today, window = scheduleWindow(today)) }
    }

    /** 날짜를 누르면 아래에 그날 일정이 나온다. 다른 달의 날짜면 그 달로 넘어간다 */
    fun onDateSelected(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date, month = YearMonth.from(date)) }
        load()
    }

    fun onPreviousMonth() = moveMonth(-1)

    fun onNextMonth() = moveMonth(1)

    /** 달을 넘기면 그 달에 오늘이 있으면 오늘을, 없으면 1일을 고른다 */
    private fun moveMonth(direction: Long) {
        val state = _uiState.value
        if (if (direction < 0) !state.canGoPrevious else !state.canGoNext) return
        val month = state.month.plusMonths(direction)
        val selected = if (YearMonth.from(state.today) == month) state.today else month.atDay(1)
        _uiState.update { it.copy(month = month, selectedDate = selected) }
        load()
    }

    /** 예정·미수행 일정 줄을 누르면 W24(하지 않은 일정)나 예정 일정 시트를 연다. 보내는 중에는 열지 않는다 */
    fun onScheduleClick(scheduleId: Long) {
        val state = _uiState.value
        if (state.isSubmitting) return
        val item = state.visibleItems.find { it.scheduleId == scheduleId }?.takeIf { it.canEdit } ?: return
        _uiState.update { it.copy(sheet = ScheduleSheet.Edit(item, state.selectedDate)) }
    }

    /** W23 고른 날짜에 넣을 루틴 시트를 연다. 루틴은 사본에서 읽고, 그날 이미 있는 루틴에 표시한다(결정 7, Q-WORKOUT-01) */
    fun onAddClick() {
        syncToday()
        val state = _uiState.value
        if (!state.canAdd || state.isSubmitting) return
        val date = state.selectedDate
        val existing = state.visibleItems.mapNotNull { it.routineId }.toSet()
        viewModelScope.launch {
            val routines =
                try {
                    routineRepository.getRoutines()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            val options = routines.map { r -> RoutineOption(r.id, r.name, r.exercises.size, r.exercises.sumOf { it.targets.size }) }
            _uiState.update {
                if (it.selectedDate == date && it.canAdd) it.copy(sheet = ScheduleSheet.Add(date, options, existing)) else it
            }
        }
    }

    /** W23에서 루틴 줄을 고른다. 넣기는 [onAddConfirm]이 보낸다 */
    fun onRoutinePicked(routineId: Long) {
        _uiState.update { state ->
            val sheet = state.sheet as? ScheduleSheet.Add ?: return@update state
            state.copy(sheet = sheet.copy(selected = routineId))
        }
    }

    /**
     * W23 "… 넣기". 화면을 연 채 한국 자정이 지났으면 오늘을 다시 잡고, 지난 날짜가 됐으면 보내지 않는다(D49, 리뷰 F4).
     * 연결 오류는 응답만 잃었을 수 있어 다시 예약하라고 하지 않고 새로고침으로 확인하게 한다(계약, 리뷰 F6)
     */
    fun onAddConfirm() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Add ?: return
        val routineId = sheet.selected ?: return
        syncToday()
        if (sheet.date < _uiState.value.today) {
            _uiState.update { it.copy(sheet = null, notice = ScheduleNotice.INVALID_DATE) }
            return
        }
        submit(networkNotice = ScheduleNotice.CREATE_UNCONFIRMED) {
            scheduleRepository.createSchedule(routineId, sheet.date)
        }
    }

    /** W24·예정 시트의 "날짜 옮기기". W25 시트로 바꾸고, 옮길 수 있는 4주의 다른 일정을 읽어 표시한다 */
    fun onMoveClick() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Edit ?: return
        _uiState.update { it.copy(sheet = ScheduleSheet.Move(sheet.item, sheet.date)) }
        val range = moveRange(_uiState.value.today)
        viewModelScope.launch {
            val busy =
                try {
                    scheduleRepository
                        .getSchedules(range.start, range.endInclusive)
                        .filter { it.id != sheet.item.scheduleId }
                        .map { it.scheduledDate }
                        .toSet()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptySet()
                }
            _uiState.update { state ->
                val move = state.sheet as? ScheduleSheet.Move
                if (move?.item?.scheduleId == sheet.item.scheduleId) state.copy(sheet = move.copy(busy = busy)) else state
            }
        }
    }

    /** W25에서 날짜를 고른다. 오늘 이전과 보이는 4주 밖은 고르지 않는다(D49) */
    fun onMoveDateSelected(date: LocalDate) {
        _uiState.update { state ->
            val move = state.sheet as? ScheduleSheet.Move ?: return@update state
            if (date < state.today || date !in moveRange(state.today)) return@update state
            state.copy(sheet = move.copy(selected = date))
        }
    }

    /** 자정이 지났을 수 있어 오늘과 받는 기간을 다시 잡은 뒤 확정 여부를 본다(리뷰 F4) */
    fun onMoveConfirm() {
        syncToday()
        val state = _uiState.value
        val move = state.sheet as? ScheduleSheet.Move ?: return
        val date = move.selected ?: return
        if (!state.canConfirmMove) return
        submit {
            guardEditable(move.item.scheduleId)
            scheduleRepository.moveSchedule(move.item.scheduleId, date)
        }
    }

    fun onMoveCancel() = _uiState.update { if (it.sheet is ScheduleSheet.Move) it.copy(sheet = null) else it }

    fun onDeleteClick() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Edit ?: return
        _uiState.update { it.copy(sheet = ScheduleSheet.DeleteConfirm(sheet.item, sheet.date)) }
    }

    fun onDeleteConfirm() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.DeleteConfirm ?: return
        val id = sheet.item.scheduleId
        submit {
            guardEditable(id)
            scheduleRepository.deleteSchedule(id)
        }
    }

    fun onSheetDismissed() = _uiState.update { it.copy(sheet = null) }

    fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

    /**
     * 쓰기 하나를 보낸다. 보내는 중이면 무시한다(결정 10). 시트는 보내는 순간 닫는다.
     * 성공하면 사본을 다시 읽고, 실패하면 안내를 띄운다. 사본은 Repository가 그대로 둔다
     */
    private fun submit(
        networkNotice: ScheduleNotice = ScheduleNotice.OFFLINE,
        block: suspend () -> Unit,
    ) {
        if (_uiState.value.isSubmitting) return
        _uiState.update { it.copy(isSubmitting = true, sheet = null, notice = null) }
        viewModelScope.launch {
            val notice =
                try {
                    block()
                    null
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BlockedException) {
                    e.notice
                } catch (e: ApiException) {
                    if (e.code == ApiException.NETWORK) networkNotice else e.toNotice()
                } catch (_: Exception) {
                    ScheduleNotice.FAILED
                }
            _uiState.update { it.copy(isSubmitting = false, notice = notice) }
            when (notice) {
                // 다른 기기에서 완료됐다. 일정을 새로 받아 "완료"로 보인다(결정 6)
                ScheduleNotice.COMPLETED -> refresh()
                // 성공했거나 서버가 없다고 해 사본이 바뀌었다
                null, ScheduleNotice.SCHEDULE_GONE -> load()
                else -> Unit
            }
        }
    }

    /**
     * 보내기 직전에 최신 사본과 이 폰의 세션으로 다시 확인한다(결정 5, 리뷰 F5). 갱신으로 서버 완료가 됐거나 이 폰에서 시작한 일정은 보내지 않는다.
     * 진행 중 세션의 업로드는 시작 당시 일정을 보내기 때문이다(Q1). 갱신으로 사본에서 사라졌으면 없음으로 안내한다
     */
    private suspend fun guardEditable(scheduleId: Long) {
        val schedule = scheduleRepository.getSchedule(scheduleId) ?: throw BlockedException(ScheduleNotice.SCHEDULE_GONE)
        if (schedule.completedOnServer || sessionRepository.getScheduleSessions().any { it.source?.scheduleId == scheduleId }) {
            throw BlockedException(ScheduleNotice.COMPLETED)
        }
    }

    private class BlockedException(
        val notice: ScheduleNotice,
    ) : Exception()

    private fun ApiException.toNotice(): ScheduleNotice =
        when (code) {
            ApiException.NETWORK -> ScheduleNotice.OFFLINE
            SCHEDULE_INVALID -> ScheduleNotice.INVALID_DATE
            ROUTINE_NOT_FOUND -> ScheduleNotice.ROUTINE_GONE
            SCHEDULE_NOT_FOUND -> ScheduleNotice.SCHEDULE_GONE
            SCHEDULE_ALREADY_COMPLETED -> ScheduleNotice.COMPLETED
            else -> ScheduleNotice.FAILED
        }

    /** 갱신 중에 다시 요청되면 지금 갱신이 끝난 뒤 한 번 더 받는다. 409 뒤의 갱신이 그 전에 출발한 낡은 응답에 묻히지 않게 한다(리뷰 F3) */
    private var refreshAgain = false

    private fun refresh() {
        if (_uiState.value.isRefreshing) {
            refreshAgain = true
            return
        }
        _uiState.update { it.copy(isRefreshing = true, refreshFailed = false) }
        viewModelScope.launch {
            val failed =
                try {
                    scheduleRepository.refreshSchedules()
                    false
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    true
                }
            _uiState.update { it.copy(isRefreshing = false, refreshFailed = failed) }
            if (refreshAgain) {
                refreshAgain = false
                refresh()
            } else if (!failed) {
                load()
            }
        }
    }

    /** 보이는 달의 점과 고른 날짜의 목록, 진행 중 세션을 한 번에 읽는다 */
    private fun load() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                val state = _uiState.value
                val date = state.selectedDate
                val month = state.month
                val loaded =
                    try {
                        read(month, date, state.today)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 사본을 읽지 못하면 그 날짜를 빈 목록으로 두고 갱신 실패와 같이 안내한다. 이전 날짜의 목록을 남기지 않는다(리뷰 D)
                        _uiState.update {
                            if (it.selectedDate == date) it.copy(items = emptyList(), itemsDate = date, refreshFailed = true) else it
                        }
                        return@launch
                    }
                val cached = monthRecords?.takeIf { it.first == month }?.second
                publish(loaded, cached.orEmpty(), month, date)
                if (cached != null) return@launch
                val records = readRecords(month)
                monthRecords = month to records
                publish(loaded, records, month, date)
            }
    }

    /**
     * 일정 사본으로 만든 목록과 점에 기록을 더해 보인다. 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록은 실제로 한 날에 줄과 점으로,
     * 다른 날 한 일정은 예정일에 점 없이 줄만 남는다(REQ-WORKOUT-03). 그 사이 다른 날짜나 달로 옮겼으면 두지 않는다
     */
    private fun publish(
        loaded: Loaded,
        monthRecords: List<DayRecord>,
        month: YearMonth,
        date: LocalDate,
    ) {
        val records = monthRecords.shownOnCalendar(loaded.localSchedules, loaded.serverCompletions)
        _uiState.update {
            if (it.selectedDate == date && it.month == month) {
                it.copy(
                    items = loaded.items.withServerRecords(monthRecords),
                    records = records.filter { record -> record.date == date },
                    itemsDate = date,
                    marks = loaded.marks.toMarks(monthRecords).withRecordMarks(records, month),
                    active = loaded.active,
                )
            } else {
                it
            }
        }
    }

    /**
     * 보이는 달과 앞뒤 [RECORD_MARGIN_MONTHS]달에 끝낸 기록. 기록 Repository가 폰 기록과 서버 기록을 합치고, 연결이 없으면 폰 기록만 준다.
     * 앞뒤 달은 이 달 일정을 다른 달에 한 기록에서 실제로 한 날을 찾으려고 함께 받는다. 점과 줄은 보이는 달 것만 그린다.
     * 그 밖의 실패는 빈 목록으로 두어 달력과 일정 목록을 막지 않는다
     */
    private suspend fun readRecords(month: YearMonth): List<DayRecord> =
        try {
            recordRepository
                .getRecordPage(
                    month.minusMonths(RECORD_MARGIN_MONTHS).atDay(1),
                    month.plusMonths(RECORD_MARGIN_MONTHS).atEndOfMonth(),
                ).dayRecords()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }

    private suspend fun read(
        month: YearMonth,
        date: LocalDate,
        today: LocalDate,
    ): Loaded {
        val from = minOf(month.atDay(1), date)
        val to = maxOf(month.atEndOfMonth(), date)
        val schedules = scheduleRepository.getSchedules(from, to)
        val active = sessionRepository.getActiveSession()?.activeTile()
        val scheduleSessions = sessionRepository.getScheduleSessions()
        val localSchedules = scheduleSessions.associate { it.clientId.lowercase() to it.source?.scheduledDate }
        if (schedules.isEmpty()) return Loaded(emptyList(), emptyList(), active, localSchedules, emptyMap())
        val routines = routineRepository.getRoutines().associateBy { it.id }
        val sessions = scheduleSessions.associateBy { it.source?.scheduleId }
        val marks =
            schedules
                .filter { YearMonth.from(it.scheduledDate) == month }
                .map {
                    val local = sessions[it.id]
                    ScheduleMark(it.scheduledDate, it.status(local, today), local?.performedOn(), it.completedSessionId)
                }
        val serverCompletions =
            schedules.mapNotNull { schedule -> schedule.completedSessionId?.let { it to schedule.scheduledDate } }.toMap()
        val items =
            schedules.filter { it.scheduledDate == date }.map { schedule ->
                val local = sessions[schedule.id]
                val routine = schedule.routineId?.let(routines::get)
                ScheduleItem(
                    scheduleId = schedule.id,
                    // 시작한 일정은 시작 당시 이름을 쓴다. 그 뒤 루틴이 바뀌거나 지워져도 기록의 이름은 그대로다(D50)
                    routineName = local?.source?.routineName ?: routine?.name,
                    exerciseCount = routine?.exercises?.size ?: 0,
                    setCount = routine?.exercises?.sumOf { it.targets.size } ?: 0,
                    status = schedule.status(local, today),
                    performedOn = local?.performedOn(),
                    sessionClientId = local?.clientId,
                    routineId = schedule.routineId,
                    completedSessionId = schedule.completedSessionId,
                )
            }
        return Loaded(items, marks, active, localSchedules, serverCompletions)
    }

    /** 끝낸 세션의 종료 시각 한국 날짜. 기록 목록·달력의 기록 줄과 같은 기준이다(Q-WORKOUT-24) */
    private fun WorkoutSession.performedOn(): LocalDate? = endedAt?.atZone(SCHEDULE_ZONE)?.toLocalDate()

    /**
     * @property marks 보이는 달의 일정마다 점 재료. 다른 날 한 완료 일정은 기록을 받은 뒤 [toMarks]가 뺀다
     * @property localSchedules 이 폰에서 일정으로 시작한 세션 ID(소문자)와 예정일. 예정일에 한 기록은 일정 줄로 보이므로 기록 줄과 점에서 뺀다
     * @property serverCompletions 읽은 일정에 서버가 연결한 완료 세션의 서버 ID와 예정일
     */
    private class Loaded(
        val items: List<ScheduleItem>,
        val marks: List<ScheduleMark>,
        val active: TodayTile.Active?,
        val localSchedules: Map<String, LocalDate?>,
        val serverCompletions: Map<Long, LocalDate>,
    )
}

/** W25가 보이는 날짜: 오늘이 속한 주의 월요일부터 [MOVE_WEEKS]주 */
internal fun moveRange(today: LocalDate): ClosedRange<LocalDate> {
    val monday = today.minusDays(today.dayOfWeek.value - 1L)
    return monday..monday.plusWeeks(MOVE_WEEKS).minusDays(1)
}

/** 달력이 기록을 받는 보이는 달 앞뒤 달 수. 늦게 시작한 일정이 다음 달에 끝나도 실제로 한 날을 찾는다 */
private const val RECORD_MARGIN_MONTHS = 1L

private const val SCHEDULE_INVALID = "WORKOUT_SCHEDULE_INVALID"
private const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
private const val SCHEDULE_NOT_FOUND = "WORKOUT_SCHEDULE_NOT_FOUND"
private const val SCHEDULE_ALREADY_COMPLETED = "WORKOUT_SCHEDULE_ALREADY_COMPLETED"
