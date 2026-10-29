package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.time.Duration
import javax.inject.Inject

/**
 * 운동 완료 화면(REQ-WORKOUT-25 중 운동 시간, D42, S15P31E101-102). 폰에 저장된 세션 행을 관찰하므로 서버 응답을 기다리지 않고,
 * 업로드가 전송 상태를 바꾸면 다시 그린다. 프로세스가 다시 만들어져도 SavedStateHandle의 ID로 다시 읽는다.
 */
@HiltViewModel
class WorkoutFinishViewModel
    @Inject
    constructor(
        sessionRepository: WorkoutSessionRepository,
        savedStateHandle: SavedStateHandle,
    ) : ViewModel() {
        private val clientId: String? = savedStateHandle[WorkoutFinishNavigation.ARG_CLIENT_ID]

        val uiState: StateFlow<WorkoutFinishUiState> =
            (clientId?.let(sessionRepository::observeSession) ?: flowOf(null))
                .map { WorkoutFinishUiState(isLoading = false, result = it?.toResult()) }
                // 기기 데이터를 읽지 못하면 찾을 수 없음과 같이 운동 홈으로 보낸다
                .catch { emit(WorkoutFinishUiState(isLoading = false)) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), WorkoutFinishUiState())

        private companion object {
            const val STOP_TIMEOUT_MILLIS = 5_000L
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
