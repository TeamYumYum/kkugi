package com.nyamnyam.feature.workout.ui.workouthome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.ui.routinelist.GoalSaveError
import com.nyamnyam.feature.workout.ui.routinelist.recommendTimes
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
 * 운동 탭(W1·W14) 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층). 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 * 루틴·일정·세션은 폰 사본을 읽고, 주간 목표와 스트릭만 서버에서 받는다. 운동은 오프라인에서도 기록되므로 서버 실패는 화면을 막지 않는다.
 *
 * @param clock 오늘과 이번 주(한국 날짜)를 정한다. 테스트가 고정한다(플랜 S15P31E101-641 결정 15)
 */
@HiltViewModel
class WorkoutHomeViewModel internal constructor(
    private val catalogRepository: ExerciseCatalogRepository,
    private val routineRepository: RoutineRepository,
    private val sessionRepository: WorkoutSessionRepository,
    private val scheduleRepository: WorkoutScheduleRepository,
    private val weeklyRepository: WeeklyWorkoutRepository,
    private val clock: Clock,
) : ViewModel() {
    @Inject
    constructor(
        catalogRepository: ExerciseCatalogRepository,
        routineRepository: RoutineRepository,
        sessionRepository: WorkoutSessionRepository,
        scheduleRepository: WorkoutScheduleRepository,
        weeklyRepository: WeeklyWorkoutRepository,
    ) : this(catalogRepository, routineRepository, sessionRepository, scheduleRepository, weeklyRepository, Clock.systemUTC())

    private val _uiState = MutableStateFlow(WorkoutHomeUiState())
    val uiState: StateFlow<WorkoutHomeUiState> = _uiState.asStateFlow()

    /** 마지막으로 읽은 사본. 다시 읽기가 실패하면 이 값을 그대로 보인다 */
    private var local: LocalCopy? = null
    private var goal: WeeklyGoal? = null
    private var streak: WorkoutStreak? = null
    private var loadJob: Job? = null

    init {
        // 진입 때 카탈로그 사본을 조용히 갱신한다(D31). 실패하면 기존 사본을 쓴다.
        // 완료 화면이 저장 전에 보일 마지막 서버 스트릭도 받아 둔다(S15P31E101-358 리뷰 F6)
        viewModelScope.launch {
            ignoringFailure { catalogRepository.refreshCatalog() }
            ignoringFailure { weeklyRepository.getStreak() }
        }
    }

    /**
     * 화면이 보일 때마다 부른다. 사본을 먼저 읽어 그린 뒤 루틴·일정 사본을 서버에서 갱신하고 다시 읽는다(D32, 결정 14).
     * 갱신 실패(오프라인·저장 실패)는 무시한다. 목표·스트릭은 함께 받는다.
     */
    fun onResume() {
        loadJob?.cancel()
        loadJob =
            viewModelScope.launch {
                readLocal()
                launch { loadGoal() }
                ignoringFailure { routineRepository.refreshRoutines() }
                ignoringFailure { scheduleRepository.refreshSchedules() }
                readLocal()
            }
    }

    fun onRetry() = onResume()

    /** W14·목표 없는 W1의 칩. 고르면 바로 저장한다(결정 10). 저장 중에는 다시 받지 않는다 */
    fun onGoalSelected(count: Int) {
        if (_uiState.value.goalSaving) return
        _uiState.update { it.copy(goalSaving = true, goalError = null, goalNeeded = false) }
        viewModelScope.launch {
            try {
                goal = weeklyRepository.setGoal(count)
                _uiState.update { it.copy(goalSaving = false) }
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(goalSaving = false, goalError = saveErrorOf(e)) }
            }
        }
    }

    /** 추천은 루틴 목록과 같은 횟수로 연다. 목표가 없으면 이동하지 않고 칩을 먼저 고르라고 안내한다(결정 11) */
    fun onRecommend() {
        val times = goal?.recommendTimes()
        _uiState.update { if (times != null) it.copy(openRecommend = times, goalNeeded = false) else it.copy(goalNeeded = true) }
    }

    fun onRecommendOpened() = _uiState.update { it.copy(openRecommend = null) }

    private suspend fun readLocal() {
        try {
            val today = clock.scheduleToday()
            val week = weekOf(today)
            val routines = routineRepository.getRoutines()
            val schedules = scheduleRepository.getSchedules(week.start, week.endInclusive)
            val sessions = sessionRepository.getScheduleSessions()
            val active = sessionRepository.getActiveSession()
            local = LocalCopy(routines, schedules, sessions, active)
            _uiState.update { it.copy(isLoading = false, loadFailed = false) }
            publish()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 한 번이라도 읽었으면 마지막 사본을 그대로 보인다
            if (local == null) _uiState.update { it.copy(isLoading = false, loadFailed = true) }
        }
    }

    private suspend fun loadGoal() {
        var offline = false
        goal =
            try {
                weeklyRepository.getGoal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                offline = e.isConnectionFailure()
                orNull { weeklyRepository.lastGoal() } ?: goal
            }
        streak =
            try {
                weeklyRepository.getStreak()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                offline = offline || e.isConnectionFailure()
                orNull { weeklyRepository.lastStreak() } ?: streak
            }
        _uiState.update { it.copy(isOffline = offline) }
        publish()
    }

    /** 사본과 서버 값에서 표시 모델을 다시 만든다 */
    private fun publish() {
        val copy = local
        val today = clock.scheduleToday()
        _uiState.update { state ->
            val base = state.copy(goal = goal, weekly = weeklyCard(goal), streakWeeks = streakWeeks(streak))
            if (copy == null) return@update base
            val tile = todayTile(copy.active, copy.routines, copy.schedules, copy.sessions, today)
            val shown = shownTodayScheduleId(tile, copy.active, copy.schedules, copy.sessions, today)
            base.copy(
                today = tile,
                weekTiles = weekTiles(copy.routines, copy.schedules, copy.sessions, today, shown),
                routineCount = copy.routines.size,
                isFirstRun = copy.routines.isEmpty() && copy.active == null,
            )
        }
    }

    private suspend fun ignoringFailure(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private suspend fun <T> orNull(block: suspend () -> T?): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun Exception.isConnectionFailure(): Boolean = (this as? ApiException)?.code == ApiException.NETWORK

    private fun saveErrorOf(e: Exception): GoalSaveError =
        when ((e as? ApiException)?.code) {
            ApiException.NETWORK -> GoalSaveError.CONNECTION
            GOAL_OUT_OF_RANGE, INVALID_INPUT -> GoalSaveError.OUT_OF_RANGE
            else -> GoalSaveError.FAILED
        }

    private data class LocalCopy(
        val routines: List<Routine>,
        val schedules: List<WorkoutSchedule>,
        val sessions: List<WorkoutSession>,
        val active: WorkoutSession?,
    )

    private companion object {
        const val GOAL_OUT_OF_RANGE = "WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE"
        const val INVALID_INPUT = "INVALID_INPUT"
    }
}
