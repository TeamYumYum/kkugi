package com.nyamnyam.feature.workout.ui.workoutfinish

import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Duration
import java.time.Instant

/**
 * [WorkoutFinishScreen]이 그리는 불변 상태. 로딩이 끝났는데 [result]가 null이면 세션을 찾을 수 없다(플랜 결정 8).
 */
data class WorkoutFinishUiState(
    val isLoading: Boolean = true,
    val result: FinishResult? = null,
)

/**
 * 끝낸 운동 하나의 결과. 운동 시간과 세트는 종료 뒤 바뀌지 않고 [uploadState]만 바뀐다(D42·D43).
 *
 * @property routineName 루틴에서 시작했으면 그 이름, 자유 운동이면 null
 * @property elapsed 종료 시각 - 시작 시각. 휴식과 백그라운드를 포함한다(D23)
 * @property exercises 완료 세트가 하나 이상인 종목만, 종료 당시 순서대로(플랜 결정 3)
 * @property rejectCode 확인 필요의 서버 오류 코드(D43, S15P31E101-341). 모르면 null
 */
data class FinishResult(
    val routineName: String?,
    val startedAt: Instant,
    val endedAt: Instant,
    val elapsed: Duration,
    val exercises: List<FinishedExercise>,
    val uploadState: WorkoutSessionState,
    val rejectCode: String? = null,
) {
    val completedSets: Int get() = exercises.sumOf { it.completedSets }
}

data class FinishedExercise(
    val name: String,
    val completedSets: Int,
)
