package com.nyamnyam.feature.workout.ui.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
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

    private fun refresh() {
        if (_uiState.value.isRefreshing) return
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
            if (!failed) load()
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
            )
        }
    }
}

private fun LocalDate.mondayOfWeek(): LocalDate = minusDays(dayOfWeek.value - 1L)
