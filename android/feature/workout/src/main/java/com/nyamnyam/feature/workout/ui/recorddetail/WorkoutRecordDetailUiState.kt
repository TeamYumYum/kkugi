package com.nyamnyam.feature.workout.ui.recorddetail

import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.model.WorkoutSession

/**
 * [WorkoutRecordDetailScreen]이 그리는 불변 상태(시안 S15P31E101-117 3장).
 *
 * @property showPlan true면 시작 당시 계획, false면 수행 기록을 보인다(플랜 결정 8)
 * @property newRecordExerciseIds 이 기록에서 새 PR을 세운 종목 ID. 수행 기록의 종목 카드에 "새 기록"을 붙인다(S15P31E101-644 결정 9)
 */
data class WorkoutRecordDetailUiState(
    val isLoading: Boolean = true,
    val session: WorkoutSession? = null,
    val failure: RecordDetailFailure? = null,
    val showPlan: Boolean = false,
    val totalVolumeKg: Long? = null,
    val personalRecords: PersonalRecordsSheet? = null,
    val newRecordExerciseIds: Set<Long> = emptySet(),
) {
    /** 자유 운동처럼 시작 구성이 비면 보기 전환을 그리지 않는다 */
    val canShowPlan: Boolean get() = session?.startExercises?.isNotEmpty() == true
}

enum class RecordDetailFailure {
    NOT_FOUND,

    /** 서버 전용 기록인데 연결이 없다 */
    OFFLINE,
    FAILED,
}

/** 조회 중과 실패를 빈 기록과 구별한다. null이면 시트가 닫혀 있다. */
data class PersonalRecordsSheet(
    val exerciseId: Long,
    val exerciseName: String,
    val isLoading: Boolean = true,
    val failed: Boolean = false,
    val records: List<PersonalRecordResponse> = emptyList(),
)
