package com.nyamnyam.feature.workout.ui.routinelist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.scheduleToday
import com.nyamnyam.feature.workout.ui.routineeditor.DATES_WEEKS
import com.nyamnyam.feature.workout.ui.routineeditor.RoutineDatesState
import com.nyamnyam.feature.workout.ui.routineeditor.UPCOMING_DAYS
import com.nyamnyam.feature.workout.ui.routineeditor.createAll
import com.nyamnyam.feature.workout.ui.routineeditor.isConnection
import com.nyamnyam.feature.workout.ui.routineeditor.isRoutineNotFound
import com.nyamnyam.feature.workout.ui.routineeditor.toDatesError
import com.nyamnyam.feature.workout.ui.routineeditor.upcomingDatesOf
import com.nyamnyam.feature.workout.ui.routinerecommend.RoutineRecommendResult
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject

/**
 * 루틴 목록. 진입과 복귀 때 사본을 읽어 보여 주고 자동 갱신은 하지 않는다. 수동 새로고침만 서버에서 전체를 받아 교체한다(D32).
 * 의존성은 Repository 인터페이스만 받는다(규칙 viewmodel-repository-only).
 * 주간 운동 목표는 진입·복귀·새로고침 때 서버에서 다시 받는다(S15P31E101-358). 추천받기는 목표가 있어야 하고 목표 저장은 온라인 전용이다.
 * 루틴마다 일정 사본에서 다음 일정을 읽고(W18), 메뉴(W19)에서 날짜에 넣기(W22c)와 삭제(W20)를 한다. 쓰기는 온라인에서만 된다(REQ-WORKOUT-02).
 */
@HiltViewModel
class RoutineListViewModel
    internal constructor(
        private val routineRepository: RoutineRepository,
        private val weeklyRepository: WeeklyWorkoutRepository,
        private val scheduleRepository: WorkoutScheduleRepository,
        private val sessionRepository: WorkoutSessionRepository,
        private val clock: Clock,
    ) : ViewModel() {
        @Inject
        constructor(
            routineRepository: RoutineRepository,
            weeklyRepository: WeeklyWorkoutRepository,
            scheduleRepository: WorkoutScheduleRepository,
            sessionRepository: WorkoutSessionRepository,
        ) : this(routineRepository, weeklyRepository, scheduleRepository, sessionRepository, Clock.systemUTC())

        private val _uiState = MutableStateFlow(RoutineListUiState())
        val uiState: StateFlow<RoutineListUiState> = _uiState.asStateFlow()

        /** 추천 링크로 목표 시트를 열었다. 저장하면 안내 시트 없이 바로 추천 화면에 간다 */
        private var recommendAfterGoal = false

        init {
            loadCopy()
        }

        /** 편집 화면에서 돌아오면 바뀐 사본과 목표를 다시 읽는다 */
        fun onResume() {
            loadCopy()
            loadGoal()
            loadStreak()
        }

        /**
         * 새 루틴을 저장하고 돌아왔다. 그 루틴이 첫 루틴(사본에 하나뿐)이고 목표가 없을 때만 선택 시트를 연다(플랜 Q3, 리뷰 F5).
         * 기능 이전에 루틴이 있던 회원이나 두 번째 루틴은 카드 안내만 받는다
         */
        fun onRoutineCreated() {
            viewModelScope.launch {
                val first =
                    try {
                        routineRepository.getRoutines().size == 1
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                loadCopy()
                loadGoal(openSheetWhenUnset = first)
                loadStreak()
            }
        }

        fun onRefresh() {
            if (_uiState.value.isRefreshing) return
            _uiState.update { it.copy(isRefreshing = true, notice = null) }
            loadGoal()
            viewModelScope.launch {
                try {
                    routineRepository.refreshRoutines()
                    _uiState.update { it.copy(routines = routineRepository.getRoutines()) }
                    loadUpcoming()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val notice =
                        if (e is ApiException &&
                            e.code == ApiException.NETWORK
                        ) {
                            RoutineListNotice.CONNECTION
                        } else {
                            RoutineListNotice.REFRESH_FAILED
                        }
                    _uiState.update { it.copy(notice = notice) }
                } finally {
                    _uiState.update { it.copy(isRefreshing = false) }
                }
            }
        }

        /** 편집 화면이 계약 404(`WORKOUT_ROUTINE_NOT_FOUND`)로 돌아왔다. 사본은 이미 지워졌으므로 다시 읽고 안내한다(D50, 리뷰 E) */
        fun onRoutineGone() {
            _uiState.update { it.copy(notice = RoutineListNotice.GONE) }
            loadCopy()
        }

        fun onNoticeDismissed() = _uiState.update { it.copy(notice = null) }

        fun onRetryGoal() = loadGoal()

        /** 카드의 "목표 정하기"·"목표 바꾸기". 바꿀 때는 다음 주 목표가 골라져 있다(W02) */
        fun onOpenGoalSheet() {
            val goal = (_uiState.value.goal as? GoalCard.Loaded)?.goal
            _uiState.update { it.copy(goalSheet = goal.toSheet()) }
        }

        fun onGoalSelected(count: Int) = _uiState.update { it.copy(goalSheet = it.goalSheet?.copy(selected = count, error = null)) }

        fun onGoalSheetDismissed() {
            if (_uiState.value.goalSheet?.isSaving == true) return
            recommendAfterGoal = false
            _uiState.update { it.copy(goalSheet = null) }
        }

        /**
         * "꾸기에게 루틴 추천받기"(S15P31E101-490 결정 1·2). 목표가 있으면 그 횟수로 추천 화면에 간다.
         * 목표가 없으면 목표 시트를 먼저 열고, 저장하면 바로 추천 화면에 간다. 목표를 아직 못 읽었으면 아무것도 하지 않는다
         */
        fun onOpenRecommend() {
            val goal = (_uiState.value.goal as? GoalCard.Loaded)?.goal
            if (goal == null) {
                // 목표를 읽지 못했으면 다시 읽는다. 맨 위 목표 카드가 없어(W18) 여기서 다시 시도한다
                if (_uiState.value.goal is GoalCard.Failed) loadGoal()
                return
            }
            val times = goal.recommendTimes()
            if (times != null) {
                _uiState.update { it.copy(openRecommend = times) }
            } else {
                recommendAfterGoal = true
                _uiState.update { it.copy(goalSheet = goal.toSheet()) }
            }
        }

        fun onRecommendOpened() = _uiState.update { it.copy(openRecommend = null) }

        /** 루틴 줄의 ⋯(W19) */
        fun onOpenMenu(routineId: Long) = _uiState.update { it.copy(menuRoutineId = routineId) }

        fun onMenuDismissed() = _uiState.update { it.copy(menuRoutineId = null) }

        /** 메뉴의 "루틴 삭제". 함께 지워질 일정을 적은 확인 창(W20)을 연다 */
        fun onDeleteRequested(routineId: Long) = _uiState.update { it.copy(menuRoutineId = null, deleteRoutineId = routineId) }

        fun onDeleteDismissed() = _uiState.update { if (it.isDeleting) it else it.copy(deleteRoutineId = null) }

        /** 삭제 확인 뒤 서버에서 지운다. 이미 없다는 계약 404도 지운 것으로 본다(D50). 지운 뒤 일정 사본도 조용히 다시 받는다 */
        fun onDeleteConfirmed() {
            val state = _uiState.value
            val id = state.deleteRoutineId ?: return
            if (state.isDeleting) return
            _uiState.update { it.copy(deleteRoutineId = null, isDeleting = true, notice = null) }
            viewModelScope.launch {
                val notice =
                    try {
                        routineRepository.deleteRoutine(id)
                        RoutineListNotice.DELETED
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        when {
                            e.isRoutineNotFound() -> RoutineListNotice.DELETED
                            e.isConnection() -> RoutineListNotice.DELETE_CONNECTION
                            else -> RoutineListNotice.DELETE_FAILED
                        }
                    }
                if (notice == RoutineListNotice.DELETED) {
                    try {
                        scheduleRepository.refreshSchedules()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                }
                _uiState.update { it.copy(isDeleting = false, notice = notice) }
                loadCopy()
            }
        }

        /** 메뉴의 "날짜에 넣기"(W22c). 이 루틴이 이미 들어간 날을 표시한다 */
        fun onOpenDates(routineId: Long) {
            val routine = _uiState.value.routines.find { it.id == routineId } ?: return
            val today = clock.scheduleToday()
            _uiState.update { it.copy(menuRoutineId = null) }
            viewModelScope.launch {
                val existing =
                    readSchedules(today)
                        ?.filter { it.routineId == routineId }
                        ?.map { it.scheduledDate }
                        ?.toSet()
                        .orEmpty()
                _uiState.update {
                    it.copy(
                        dates = RoutineDatesState(routineId = routineId, routineName = routine.name, today = today, existing = existing),
                    )
                }
            }
        }

        fun onToggleDate(date: LocalDate) = _uiState.update { it.copy(dates = it.dates?.toggle(date)) }

        fun onDatesDismissed() = _uiState.update { if (it.dates?.isSaving == true) it else it.copy(dates = null) }

        /** 고른 날짜마다 일정을 만든다. 일부만 만들어졌으면 만든 날을 "이미 넣은 날"로 옮기고 나머지를 남긴다 */
        fun onConfirmDates() {
            val sheet = _uiState.value.dates ?: return
            if (sheet.isSaving || sheet.selected.isEmpty()) return
            _uiState.update { it.copy(dates = sheet.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                val result = scheduleRepository.createAll(sheet.routineId, sheet.selected)
                val error = result.error
                _uiState.update {
                    when {
                        error == null -> it.copy(dates = null, scheduledDates = result.created)
                        error.isRoutineNotFound() -> it.copy(dates = null, notice = RoutineListNotice.GONE)
                        else ->
                            it.copy(
                                dates =
                                    sheet.copy(
                                        existing = sheet.existing + result.created,
                                        selected = sheet.selected - result.created.toSet(),
                                        error = error.toDatesError(),
                                    ),
                                scheduledDates = result.created.takeIf { created -> created.isNotEmpty() },
                            )
                    }
                }
                loadCopy()
            }
        }

        fun onScheduledConsumed() = _uiState.update { it.copy(scheduledDates = null) }

        fun onRecommendPromptAccepted() = _uiState.update { it.copy(recommendPrompt = null, openRecommend = it.recommendPrompt) }

        fun onRecommendPromptDismissed() = _uiState.update { it.copy(recommendPrompt = null) }

        /** 추천 화면에서 돌아왔다. 저장했으면 사본을 다시 읽고 안내한다. 저장됐는지 모르면 서버 목록을 새로 받는다(결정 9·10) */
        fun onRecommendResult(
            result: RoutineRecommendResult,
            importedCount: Int? = null,
        ) {
            when (result) {
                RoutineRecommendResult.SAVED -> {
                    _uiState.update { it.copy(notice = RoutineListNotice.RECOMMEND_SAVED, importedCount = importedCount) }
                    loadCopy()
                    loadGoal()
                }
                RoutineRecommendResult.UNKNOWN -> {
                    // 서버 저장은 확인했지만 사본을 못 고친 경우다. 목록을 새로 받으면서 가져온 개수를 알린다.
                    // onRefresh가 시작하면서 안내를 지우므로 안내는 그 뒤에 넣는다
                    onRefresh()
                    if (importedCount != null) {
                        _uiState.update { it.copy(notice = RoutineListNotice.RECOMMEND_SAVED, importedCount = importedCount) }
                    }
                }
            }
        }

        /** 실패하면 시트를 닫지 않고 고른 값을 남긴다(플랜 결정 7). 처음 정한 목표면 추천 안내를 띄운다(S15P31E101-490 결정 2) */
        fun onGoalSave() {
            val sheet = _uiState.value.goalSheet ?: return
            val count = sheet.selected ?: return
            if (sheet.isSaving) return
            _uiState.update { it.copy(goalSheet = sheet.copy(isSaving = true, error = null)) }
            viewModelScope.launch {
                try {
                    val goal = weeklyRepository.setGoal(count)
                    val times = goal.recommendTimes()
                    val afterGoal = recommendAfterGoal
                    recommendAfterGoal = false
                    _uiState.update {
                        it.copy(
                            goal = GoalCard.Loaded(goal),
                            goalSheet = null,
                            openRecommend = if (afterGoal) times else it.openRecommend,
                            recommendPrompt = if (!afterGoal && !sheet.isChange) times else it.recommendPrompt,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _uiState.update { it.copy(goalSheet = it.goalSheet?.copy(isSaving = false, error = saveErrorOf(e))) }
                }
            }
        }

        private fun loadGoal(openSheetWhenUnset: Boolean = false) {
            viewModelScope.launch {
                try {
                    val goal = weeklyRepository.getGoal()
                    _uiState.update {
                        val open = openSheetWhenUnset && !goal.configured && it.goalSheet == null
                        it.copy(goal = GoalCard.Loaded(goal), goalSheet = if (open) goal.toSheet() else it.goalSheet)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(goal = GoalCard.Failed) }
                }
            }
        }

        /** 온라인일 때 운동 스트릭을 조용히 받아 둔다. 완료 화면이 저장 전에 마지막 서버 값으로 쓴다(리뷰 F6). 실패는 무시한다 */
        private fun loadStreak() {
            viewModelScope.launch {
                try {
                    weeklyRepository.getStreak()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
            }
        }

        private fun saveErrorOf(e: Exception): GoalSaveError =
            when ((e as? ApiException)?.code) {
                ApiException.NETWORK -> GoalSaveError.CONNECTION
                GOAL_OUT_OF_RANGE, INVALID_INPUT -> GoalSaveError.OUT_OF_RANGE
                else -> GoalSaveError.FAILED
            }

        private companion object {
            const val WEEK_DAYS = 7L
            const val GOAL_OUT_OF_RANGE = "WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE"
            const val INVALID_INPUT = "INVALID_INPUT"
        }

        private fun loadCopy() {
            viewModelScope.launch {
                try {
                    _uiState.update { it.copy(routines = routineRepository.getRoutines(), isLoading = false) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    _uiState.update { it.copy(isLoading = false, notice = RoutineListNotice.REFRESH_FAILED) }
                }
                loadUpcoming()
                loadActiveSession()
            }
        }

        /**
         * 이 폰에 진행 중인 운동이 있는지 읽는다(S15P31E101-762). 있으면 시작을 막는다. 진행 중 세션은 이 폰에 하나뿐이라 새로 시작하면
         * 운동 화면이 기존 세션과 부딪힌다. 읽지 못하면 막지 않는다. 운동 화면이 시작할 때 다시 확인한다.
         */
        private suspend fun loadActiveSession() {
            val active =
                try {
                    sessionRepository.getActiveSession() != null
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false
                }
            _uiState.update { it.copy(hasActiveSession = active) }
        }

        /** 루틴마다 아직 하지 않은 일정(W18 "다음 일정"). 일정 사본만 읽고, 읽지 못하면 줄을 비워 둔다 */
        private suspend fun loadUpcoming() {
            val today = clock.scheduleToday()
            val schedules = readSchedules(today) ?: return
            _uiState.update { state ->
                state.copy(today = today, upcoming = state.routines.associate { it.id to schedules.upcomingDatesOf(it.id, today) })
            }
        }

        private suspend fun readSchedules(today: LocalDate) =
            try {
                scheduleRepository.getSchedules(today.minusDays(DATES_WEEKS * WEEK_DAYS), today.plusDays(UPCOMING_DAYS))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
    }

/** 추천에 쓸 횟수. 처음 정한 주는 이번 주 목표가 1회라 회원이 고른 다음 주 값을 먼저 본다(S15P31E101-490 결정 1) */
internal fun WeeklyGoal.recommendTimes(): Int? = if (configured) nextWeek?.targetCount ?: thisWeek?.targetCount else null

private fun WeeklyGoal?.toSheet(): GoalSheet =
    if (this?.configured == true) {
        GoalSheet(isChange = true, selected = nextWeek?.targetCount, thisWeekTarget = thisWeek?.targetCount)
    } else {
        GoalSheet(isChange = false)
    }
