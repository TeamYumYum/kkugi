package com.nyamnyam.feature.workout.ui.workoutstart

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.ui.workouthome.TodayTile
import com.nyamnyam.feature.workout.ui.workouthome.activeTile
import com.nyamnyam.feature.workout.ui.workouthome.todayTile
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import javax.inject.Inject

/**
 * 운동 시작 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 * 루틴·일정·세션은 폰 사본만 읽는다. 운동 탭이 보일 때 사본을 이미 갱신하므로 여기서는 서버를 부르지 않는다.
 *
 * @param clock 오늘(한국 날짜)을 정한다. 테스트가 고정한다
 */
@HiltViewModel
class WorkoutStartViewModel internal constructor(
    private val routineRepository: RoutineRepository,
    private val sessionRepository: WorkoutSessionRepository,
    private val scheduleRepository: WorkoutScheduleRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        routineRepository: RoutineRepository,
        sessionRepository: WorkoutSessionRepository,
        scheduleRepository: WorkoutScheduleRepository,
    ) : this(routineRepository, sessionRepository, scheduleRepository, Clock.systemUTC())

    private val _uiState = MutableStateFlow(WorkoutStartUiState())
    val uiState: StateFlow<WorkoutStartUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /** 한 번이라도 읽었다. 다시 읽기가 실패하면 마지막 값을 그대로 보인다 */
    private var loaded = false

    /** 화면이 보일 때마다 부른다. 루틴 편집에서 새 루틴을 만들고 돌아오면 목록에 바로 보인다 */
    fun onResume() {
        loadJob?.cancel()
        loadJob = viewModelScope.launch { load() }
    }

    fun onRetry() {
        _uiState.update { it.copy(isLoading = true, loadFailed = false) }
        onResume()
    }

    private suspend fun load() {
        try {
            val today = clock.scheduleToday()
            val active = sessionRepository.getActiveSession()
            val routines = routineRepository.getRoutines()
            val schedules = scheduleRepository.getSchedules(today, today)
            val sessions = sessionRepository.getScheduleSessions()
            // 운동 탭의 오늘 타일과 같은 규칙으로 고른다. 진행 중 세션은 따로 보이므로 여기서는 넘기지 않는다
            val scheduled = todayTile(null, routines, schedules, sessions, today) as? TodayTile.Scheduled
            loaded = true
            _uiState.value =
                WorkoutStartUiState(
                    isLoading = false,
                    active = active?.activeTile(),
                    todaySchedule = scheduled,
                    routines =
                        routines.map { routine ->
                            RoutineChoice(routine.id, routine.name, routine.exercises.size, routine.exercises.sumOf { it.targets.size })
                        },
                )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _uiState.update { it.copy(isLoading = false, loadFailed = !loaded) }
        }
    }
}
