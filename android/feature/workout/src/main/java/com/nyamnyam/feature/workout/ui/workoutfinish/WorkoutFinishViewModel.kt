package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Duration
import javax.inject.Inject

/**
 * 운동 완료 화면(REQ-WORKOUT-25 중 운동 시간, D42, S15P31E101-102). 폰에 저장된 세션 행을 관찰하므로 서버 응답을 기다리지 않고,
 * 업로드가 전송 상태를 바꾸면 다시 그린다. 프로세스가 다시 만들어져도 SavedStateHandle의 ID로 다시 읽는다.
 *
 * 운동 스트릭(S15P31E101-358)은 전송 상태를 따른다. 저장 전에는 마지막 서버 값과 대기를 보이고, 저장 완료가 되면 다시 조회한다.
 * 서버가 달성이라고 답했는데 스트릭에 아직 이번 주가 없으면 반영 중으로 보고 몇 번 더 조회한다(플랜 결정 5·6).
 */
@HiltViewModel
class WorkoutFinishViewModel
    @Inject
    constructor(
        sessionRepository: WorkoutSessionRepository,
        private val weeklyRepository: WeeklyWorkoutRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val clientId: String? = savedStateHandle[WorkoutFinishNavigation.ARG_CLIENT_ID]
        private val session = clientId?.let(sessionRepository::observeSession) ?: flowOf(null)

        /** 스트릭과 그 값을 만든 전송 상태. 화면의 전송 상태와 다른 상태에서 만든 값은 붙이지 않아 둘이 어긋난 화면이 나오지 않는다 */
        private val streak = MutableStateFlow<Pair<WorkoutSessionState, FinishStreak>?>(null)

        val uiState: StateFlow<WorkoutFinishUiState> =
            session
                .map { WorkoutFinishUiState(isLoading = false, result = it?.toResult()) }
                // 기기 데이터를 읽지 못하면 찾을 수 없음과 같이 운동 홈으로 보낸다
                .catch { emit(WorkoutFinishUiState(isLoading = false)) }
                .combine(streak) { state, streak -> state to streak }
                .scan(WorkoutFinishUiState()) { previous, (state, streak) ->
                    val matched = streak?.takeIf { it.first == state.result?.uploadState }?.second
                    state.copy(streak = (matched ?: previous.streak).takeIf { state.result != null })
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), WorkoutFinishUiState())

        /** 화면이 보이는 동안(STARTED 이상)만 스트릭을 조회한다. Route가 생명주기에 맞춰 바꾼다(리뷰 F4) */
        private val visible = MutableStateFlow(false)

        init {
            // 화면이 가려지거나 세션이 사라지면 진행 중 조회·대기를 취소한다. 다시 보이면 같은 전송 상태라도 다시 처리한다
            viewModelScope.launch {
                session
                    .map { it?.toResult()?.uploadState }
                    .catch { emit(null) }
                    .combine(visible) { state, visible -> state.takeIf { visible } }
                    .distinctUntilChanged()
                    .collectLatest { state -> state?.let { updateStreak(it) } }
            }
        }

        fun onStart() {
            visible.value = true
        }

        fun onStop() {
            visible.value = false
        }

        private suspend fun updateStreak(state: WorkoutSessionState) {
            when (state) {
                // 이미 확인한 서버 값을 보이고 있으면 다시 부르지 않는다. 대기·반영 중이면 복귀 때 다시 조회한다
                WorkoutSessionState.SAVED ->
                    if (streak.value?.let { it.first == state && it.second.status == StreakStatus.SHOWN } != true) refetch()
                // 서버가 거절한 기록은 스트릭에 들어가지 않는다. 마지막 값만 보인다
                WorkoutSessionState.NEEDS_ATTENTION -> streak.value = state to lastKnown(StreakStatus.SHOWN)
                WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.UPLOADING, WorkoutSessionState.IN_PROGRESS ->
                    streak.value = state to lastKnown(StreakStatus.WAITING)
            }
        }

        private suspend fun refetch() {
            for (attempt in 0..REFLECT_RETRIES) {
                if (attempt > 0) delay(REFLECT_RETRY_MILLIS)
                val (current, goal) =
                    try {
                        weeklyRepository.getStreak() to weeklyRepository.getGoal()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // 연결이 끊겼으면 마지막 서버 값과 대기를 보인다. 화면에 다시 돌아오면 다시 조회한다
                        streak.value = WorkoutSessionState.SAVED to lastKnown(StreakStatus.WAITING)
                        return
                    }
                val reflecting = goal.progress?.achieved == true && current.lastWeekStartDate != goal.thisWeek?.weekStartDate
                val status = if (reflecting) StreakStatus.REFLECTING else StreakStatus.SHOWN
                streak.value = WorkoutSessionState.SAVED to FinishStreak(current.currentWeeks, goal, status)
                if (!reflecting) return
            }
        }

        private suspend fun lastKnown(status: StreakStatus) =
            FinishStreak(weeklyRepository.lastStreak()?.currentWeeks, weeklyRepository.lastGoal(), status)

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L

            /** 반영 중이면 처음 조회 뒤 이만큼 더 조회한다(플랜 결정 6) */
            const val REFLECT_RETRIES = 3
            const val REFLECT_RETRY_MILLIS = 2_000L
        }
    }

/** 종료한 세션만 결과가 된다. 진행 중 세션은 아직 끝나지 않았으므로 찾을 수 없음으로 본다 */
internal fun WorkoutSession.toResult(): FinishResult? {
    val ended = endedAt ?: return null
    if (state == WorkoutSessionState.IN_PROGRESS) return null
    return FinishResult(
        routineName = source?.routineName,
        startedAt = startedAt,
        endedAt = ended,
        elapsed = Duration.between(startedAt, ended),
        exercises =
            performedExercises
                .sortedBy { it.sortOrder }
                .map { FinishedExercise(it.exerciseName, it.sets.count { set -> set.status == SetStatus.COMPLETED }) }
                .filter { it.completedSets > 0 },
        uploadState = state,
        rejectCode = rejectCode,
    )
}
