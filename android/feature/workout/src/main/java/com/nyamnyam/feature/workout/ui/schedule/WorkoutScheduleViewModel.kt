package com.nyamnyam.feature.workout.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.data.model.scheduleWindow
import com.nyamnyam.feature.workout.data.model.status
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
import javax.inject.Inject

/**
 * 날짜별 일정(REQ-WORKOUT-03·09, D03·D04·D07·D32·D48). 진입 때 사본을 먼저 보이고 뒤에서 일정을 갱신한다.
 * 일정 상태는 일정 사본과 이 폰의 세션으로 계산한다(플랜 S15P31E101-119 결정 6). 의존성은 Repository 인터페이스만 받는다.
 * 예약·이동·삭제는 온라인에서만 한다. 성공하면 Repository가 바꾼 사본을 다시 읽고, 실패하면 사본을 그대로 두고 안내한다(REQ-WORKOUT-20, 플랜 S15P31E101-332).
 */
@HiltViewModel
class WorkoutScheduleViewModel internal constructor(
    private val scheduleRepository: WorkoutScheduleRepository,
    private val routineRepository: RoutineRepository,
    private val sessionRepository: WorkoutSessionRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        scheduleRepository: WorkoutScheduleRepository,
        routineRepository: RoutineRepository,
        sessionRepository: WorkoutSessionRepository,
    ) : this(scheduleRepository, routineRepository, sessionRepository, Clock.systemUTC())

    private val _uiState: MutableStateFlow<WorkoutScheduleUiState>
    val uiState: StateFlow<WorkoutScheduleUiState>

    // 날짜를 빠르게 바꿀 때 앞선 읽기가 늦게 끝나 다른 날짜의 목록을 덮지 않게 한다
    private var loadJob: Job? = null

    init {
        val today = clock.scheduleToday()
        val weekStart = today.mondayOfWeek()
        _uiState = MutableStateFlow(WorkoutScheduleUiState(today, weekStart, today, scheduleWindow(today)))
        uiState = _uiState.asStateFlow()
        load()
        refresh()
    }

    /** 운동 화면에서 돌아오면 진행 중·완료 상태가 바뀌었을 수 있어 다시 읽는다. 그 사이 한국 자정이 지났으면 오늘과 기간도 바꾼다(리뷰 C) */
    fun onResume() {
        syncToday()
        load()
    }

    fun onRefresh() {
        syncToday()
        refresh()
    }

    /** 오늘이 바뀌었으면 오늘과 받는 기간을 다시 잡는다. 보고 있던 주와 날짜는 그대로 두고, 상태는 다음 읽기가 새 오늘로 계산한다 */
    private fun syncToday() {
        val today = clock.scheduleToday()
        _uiState.update { if (it.today == today) it else it.copy(today = today, window = scheduleWindow(today)) }
    }

    fun onDateSelected(date: LocalDate) {
        _uiState.update { it.copy(selectedDate = date) }
        load()
    }

    fun onPreviousWeek() = moveWeek(-1)

    fun onNextWeek() = moveWeek(1)

    private fun moveWeek(direction: Long) {
        val state = _uiState.value
        if (if (direction < 0) !state.canGoPrevious else !state.canGoNext) return
        val weekStart = state.weekStart.plusWeeks(direction)
        _uiState.update { it.copy(weekStart = weekStart, selectedDate = weekStart) }
        load()
    }

    /** 예정·미수행 일정 줄을 누르면 옮기기·지우기 시트를 연다. 옮기기 모드나 보내는 중에는 열지 않는다 */
    fun onScheduleClick(scheduleId: Long) {
        val state = _uiState.value
        if (state.moving != null || state.isSubmitting) return
        val item = state.visibleItems.find { it.scheduleId == scheduleId }?.takeIf { it.canEdit } ?: return
        _uiState.update { it.copy(sheet = ScheduleSheet.Edit(item, state.selectedDate)) }
    }

    /** 고른 날짜에 예약할 루틴 시트를 연다. 루틴은 사본에서 읽는다(결정 7) */
    fun onAddClick() {
        syncToday()
        val state = _uiState.value
        if (!state.canAdd || state.isSubmitting) return
        val date = state.selectedDate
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
            _uiState.update { if (it.selectedDate == date && it.canAdd) it.copy(sheet = ScheduleSheet.Add(date, options)) else it }
        }
    }

    /**
     * 루틴 줄을 누르면 바로 예약한다(플랜 Q2). 화면을 연 채 한국 자정이 지났으면 오늘을 다시 잡고, 지난 날짜가 됐으면 보내지 않는다(D49, 리뷰 F4).
     * 연결 오류는 응답만 잃었을 수 있어 다시 예약하라고 하지 않고 새로고침으로 확인하게 한다(계약, 리뷰 F6)
     */
    fun onRoutinePicked(routineId: Long) {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Add ?: return
        syncToday()
        if (sheet.date < _uiState.value.today) {
            _uiState.update { it.copy(sheet = null, notice = ScheduleNotice.INVALID_DATE) }
            return
        }
        submit(onSuccess = { it }, networkNotice = ScheduleNotice.CREATE_UNCONFIRMED) {
            scheduleRepository.createSchedule(routineId, sheet.date)
        }
    }

    fun onMoveClick() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Edit ?: return
        _uiState.update { it.copy(sheet = null, moving = MovingSchedule(sheet.item.scheduleId, sheet.item.routineName, sheet.date)) }
    }

    /** 자정이 지났을 수 있어 오늘과 받는 기간을 다시 잡은 뒤 확정 여부를 본다(리뷰 F4) */
    fun onMoveConfirm() {
        syncToday()
        val state = _uiState.value
        val moving = state.moving ?: return
        if (!state.canConfirmMove) return
        val date = state.selectedDate
        submit(onSuccess = { it.copy(moving = null) }) {
            guardEditable(moving.scheduleId)
            scheduleRepository.moveSchedule(moving.scheduleId, date)
        }
    }

    fun onMoveCancel() = _uiState.update { it.copy(moving = null) }

    fun onDeleteClick() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.Edit ?: return
        _uiState.update { it.copy(sheet = ScheduleSheet.DeleteConfirm(sheet.item, sheet.date)) }
    }

    fun onDeleteConfirm() {
        val sheet = _uiState.value.sheet as? ScheduleSheet.DeleteConfirm ?: return
        val id = sheet.item.scheduleId
        submit(onSuccess = { it }) {
            guardEditable(id)
            scheduleRepository.deleteSchedule(id)
        }
    }

    fun onSheetDismissed() = _uiState.update { it.copy(sheet = null) }

    fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

    /**
     * 쓰기 하나를 보낸다. 보내는 중이면 무시한다(결정 10). 시트는 보내는 순간 닫는다.
     * 성공하면 사본을 다시 읽고, 실패하면 안내를 띄우고 옮기기 모드를 끝낸다. 사본은 Repository가 그대로 둔다
     */
    private fun submit(
        onSuccess: (WorkoutScheduleUiState) -> WorkoutScheduleUiState,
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
            _uiState.update {
                if (notice ==
                    null
                ) {
                    onSuccess(it).copy(isSubmitting = false)
                } else {
                    it.copy(isSubmitting = false, moving = null, notice = notice)
                }
            }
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

    private fun load() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                val state = _uiState.value
                val date = state.selectedDate
                val items =
                    try {
                        items(date, state.today)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 사본을 읽지 못하면 그 날짜를 빈 목록으로 두고 갱신 실패와 같이 안내한다. 이전 날짜의 목록을 남기지 않는다(리뷰 D)
                        _uiState.update {
                            if (it.selectedDate == date) it.copy(items = emptyList(), itemsDate = date, refreshFailed = true) else it
                        }
                        return@launch
                    }
                _uiState.update { if (it.selectedDate == date) it.copy(items = items, itemsDate = date) else it }
            }
    }

    private suspend fun items(
        date: LocalDate,
        today: LocalDate,
    ): List<ScheduleItem> {
        val schedules = scheduleRepository.getSchedules(date, date)
        if (schedules.isEmpty()) return emptyList()
        val routines = routineRepository.getRoutines().associateBy { it.id }
        val sessions = sessionRepository.getScheduleSessions().associateBy { it.source?.scheduleId }
        return schedules.map { schedule ->
            val local = sessions[schedule.id]
            val routine = schedule.routineId?.let(routines::get)
            ScheduleItem(
                scheduleId = schedule.id,
                // 시작한 일정은 시작 당시 이름을 쓴다. 그 뒤 루틴이 바뀌거나 지워져도 기록의 이름은 그대로다(D50)
                routineName = local?.source?.routineName ?: routine?.name,
                exerciseCount = routine?.exercises?.size ?: 0,
                setCount = routine?.exercises?.sumOf { it.targets.size } ?: 0,
                status = schedule.status(local, today),
                performedOn = local?.endedAt?.atZone(SCHEDULE_ZONE)?.toLocalDate(),
                sessionClientId = local?.clientId,
            )
        }
    }
}

private const val SCHEDULE_INVALID = "WORKOUT_SCHEDULE_INVALID"
private const val ROUTINE_NOT_FOUND = "WORKOUT_ROUTINE_NOT_FOUND"
private const val SCHEDULE_NOT_FOUND = "WORKOUT_SCHEDULE_NOT_FOUND"
private const val SCHEDULE_ALREADY_COMPLETED = "WORKOUT_SCHEDULE_ALREADY_COMPLETED"

private fun LocalDate.mondayOfWeek(): LocalDate = minusDays(dayOfWeek.value - 1L)
