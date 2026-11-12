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
import com.nyamnyam.feature.workout.ui.routinelist.GoalSheet
import com.nyamnyam.feature.workout.ui.routinelist.recommendTimes
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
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

    /** 목표를 저장할 때마다 늘린다. 저장 전에 보낸 목표 조회의 늦은 응답이 저장한 목표를 덮지 않게 한다(리뷰 F3) */
    private var goalVersion = 0

    /** 루틴·일정 갱신을 한 번이라도 시도했다. 그 전에는 빈 사본을 W14로 보이지 않는다(리뷰 F4) */
    private var refreshAttempted = false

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
        _uiState.update { it.copy(recommendSaved = false) }
        loadJob =
            viewModelScope.launch {
                readLocal()
                launch { loadGoal() }
                ignoringFailure { routineRepository.refreshRoutines() }
                ignoringFailure { scheduleRepository.refreshSchedules() }
                refreshAttempted = true
                readLocal()
            }
    }

    fun onRetry() = onResume()

    /**
     * 추천 화면에서 돌아왔다(S15P31E101-490). 저장했으면 루틴 목록과 같은 안내를 띄운다.
     * 사본은 같은 복귀의 [onResume]이 서버에서 다시 받으므로 저장됐는지 모르는 경우(UNKNOWN)도 따로 할 일이 없다(리뷰 F6)
     */
    fun onRecommendResult(result: RoutineRecommendResult) {
        if (result == RoutineRecommendResult.SAVED) _uiState.update { it.copy(recommendSaved = true) }
    }

    /** "다른 횟수" 칩. 루틴 목록과 같은 1~7회 목표 시트를 연다(REQ-COACH-16, 리뷰 F1) */
    fun onOpenGoalSheet() {
        val current = goal?.takeIf { it.configured }
        val sheet =
            if (current != null) {
                GoalSheet(isChange = true, selected = current.nextWeek?.targetCount, thisWeekTarget = current.thisWeek?.targetCount)
            } else {
                GoalSheet(isChange = false)
            }
        _uiState.update { it.copy(goalSheet = sheet, goalNeeded = false) }
    }

    fun onGoalSheetSelected(count: Int) = _uiState.update { it.copy(goalSheet = it.goalSheet?.copy(selected = count, error = null)) }

    fun onGoalSheetDismissed() {
        if (_uiState.value.goalSheet?.isSaving == true) return
        _uiState.update { it.copy(goalSheet = null) }
    }

    fun onGoalSheetSave() {
        val sheet = _uiState.value.goalSheet ?: return
        val count = sheet.selected ?: return
        if (sheet.isSaving || _uiState.value.goalSaving) return
        _uiState.update { it.copy(goalSheet = sheet.copy(isSaving = true, error = null)) }
        goalVersion++
        viewModelScope.launch {
            try {
                goal = weeklyRepository.setGoal(count)
                _uiState.update { it.copy(goalSheet = null, goalError = null) }
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(goalSheet = it.goalSheet?.copy(isSaving = false, error = saveErrorOf(e))) }
            }
        }
    }

    /** W14·목표 없는 W1의 칩. 고르면 바로 저장한다(결정 10). 저장 중에는 다시 받지 않는다 */
    fun onGoalSelected(count: Int) {
        if (_uiState.value.goalSaving || _uiState.value.goalSheet?.isSaving == true) return
        _uiState.update { it.copy(goalSaving = true, goalError = null, goalNeeded = false) }
        goalVersion++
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
            // 사본이 비었으면 첫 갱신 시도가 끝날 때까지 불러오는 중으로 둔다. 서버에 루틴이 있는 회원에게 W14가 잠깐 보이지 않게 한다(리뷰 F4)
            val waiting = routines.isEmpty() && active == null && !refreshAttempted
            _uiState.update { it.copy(isLoading = waiting, loadFailed = false) }
            publish()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // 한 번이라도 읽었으면 마지막 사본을 그대로 보인다
            _uiState.update { it.copy(isLoading = false, loadFailed = local == null) }
        }
    }

    private suspend fun loadGoal() {
        var offline = false
        val version = goalVersion
        val fetched =
            try {
                weeklyRepository.getGoal()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                offline = e.isConnectionFailure()
                orNull { weeklyRepository.lastGoal() } ?: goal
            }
        // 조회하는 동안 목표를 저장했으면 저장 응답이 더 새 값이다(리뷰 F3)
        if (version == goalVersion) goal = fetched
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
