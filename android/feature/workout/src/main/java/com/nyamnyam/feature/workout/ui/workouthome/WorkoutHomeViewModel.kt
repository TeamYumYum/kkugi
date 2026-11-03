package com.nyamnyam.feature.workout.ui.workouthome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.ExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.RoutineRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 화면 상태를 [StateFlow]로 노출한다(ADR-04 ui 계층).
 * 의존성은 Repository 인터페이스만 생성자로 받는다(규칙 viewmodel-repository-only). Retrofit·Room DAO·DataSource를
 * 직접 import하지 않는다. 여러 ViewModel이 같은 로직을 쓸 때만 domain/의 UseCase를 받는다.
 * 안드로이드 UI 타입은 참조하지 않는다(규칙 viewmodel-no-android-context).
 */
@HiltViewModel
class WorkoutHomeViewModel
    @Inject
    constructor(
        private val catalogRepository: ExerciseCatalogRepository,
        private val routineRepository: RoutineRepository,
        private val sessionRepository: WorkoutSessionRepository,
        private val scheduleRepository: WorkoutScheduleRepository,
        private val weeklyRepository: WeeklyWorkoutRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(WorkoutHomeUiState())
        val uiState: StateFlow<WorkoutHomeUiState> = _uiState.asStateFlow()

        private val mutableGOverview = MutableStateFlow(GWorkoutOverview())
        internal val gOverview: StateFlow<GWorkoutOverview> = mutableGOverview.asStateFlow()
        private var gOverviewJob: kotlinx.coroutines.Job? = null

        fun onGResume() {
            gOverviewJob?.cancel()
            gOverviewJob =
                viewModelScope.launch {
                    ignoringFailure { routineRepository.refreshRoutines() }
                    ignoringFailure { scheduleRepository.refreshSchedules() }
                    ignoringFailure {
                        val routines = routineRepository.getRoutines()
                        mutableGOverview.update { it.copy(routines = routines, routinesLoaded = true) }
                    }
                    ignoringFailure {
                        val today = java.time.LocalDate.now(com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE)
                        val schedules = scheduleRepository.getSchedules(today, today)
                        val local = sessionRepository.getScheduleSessions()
                        mutableGOverview.update { it.copy(todaySchedules = schedules, scheduleSessions = local, schedulesLoaded = true) }
                    }
                    ignoringFailure {
                        val goal = weeklyRepository.getGoal()
                        mutableGOverview.update { it.copy(goal = goal) }
                    }
                    ignoringFailure {
                        val streak = weeklyRepository.getStreak()
                        mutableGOverview.update { it.copy(streak = streak) }
                    }
                }
        }

        init {
            // 운동 홈에 들어올 때 카탈로그·루틴·일정 사본을 순서대로 조용히 갱신한다(D31·D32). 실패하면 기존 사본을 그대로 쓴다.
            // 서버 오류뿐 아니라 저장 실패(저장 공간 부족 등)도 무시한다. 갱신 실패로 운동 홈이 종료되면 안 되기 때문이다.
            // 수동 새로고침은 검색 화면(-95), 루틴 목록(-114), 날짜별 일정(-119)이 맡는다
            viewModelScope.launch {
                ignoringFailure { catalogRepository.refreshCatalog() }
                ignoringFailure { routineRepository.refreshRoutines() }
                ignoringFailure { scheduleRepository.refreshSchedules() }
                // 완료 화면이 저장 전에 보일 마지막 서버 스트릭을 받아 둔다(S15P31E101-358 리뷰 F6)
                ignoringFailure { weeklyRepository.getStreak() }
            }
        }

        /** 홈에 들어오거나 돌아올 때 진행 중 세션을 다시 읽는다. 운동 화면에서 시작하거나 이어 한 결과가 반영된다 */
        fun onResume() {
            viewModelScope.launch {
                val active =
                    try {
                        sessionRepository.getActiveSession()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                _uiState.update { it.copy(activeSession = active) }
            }
        }

        fun onRefresh() {
            viewModelScope.launch {
                _uiState.update { it.copy(isLoading = true) }
                // Repository 호출 자리
                _uiState.update { it.copy(isLoading = false) }
            }
        }

        fun onExerciseSelected(id: Long) {
            viewModelScope.launch {
                val exercise =
                    try {
                        catalogRepository.searchExercises("", null).find { it.id == id }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                _uiState.update { it.copy(lastSelectedExerciseId = id, selectedExercise = exercise) }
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
    }
