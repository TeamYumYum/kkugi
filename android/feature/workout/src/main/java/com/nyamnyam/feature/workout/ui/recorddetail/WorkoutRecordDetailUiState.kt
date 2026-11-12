package com.nyamnyam.feature.workout.ui.recorddetail

import com.nyamnyam.feature.workout.data.model.WorkoutSession

/**
 * [WorkoutRecordDetailScreen]이 그리는 불변 상태(화면 설계 2 W9′-1·W9′-2·W9′a).
 *
 * @property totalVolumeKg 무게 운동의 끝낸 세트 볼륨. 모르면 null이고 "—"로 보인다
 * @property newRecordExerciseIds 이 기록에서 새 PR을 세운 종목 ID. 종목 카드에 "새 기록"을 붙인다(S15P31E101-644 결정 9). 보조 무게 종목은 뺀다(D26)
 */
data class WorkoutRecordDetailUiState(
    val isLoading: Boolean = true,
    val session: WorkoutSession? = null,
    val failure: RecordDetailFailure? = null,
    val totalVolumeKg: Long? = null,
    val newRecordExerciseIds: Set<Long> = emptySet(),
)

enum class RecordDetailFailure {
    NOT_FOUND,

    /** 서버 전용 기록인데 연결이 없다 */
    OFFLINE,
    FAILED,
}
