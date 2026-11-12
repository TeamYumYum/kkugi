package com.nyamnyam.feature.workout.data.model

import java.time.Instant

/**
 * 기록 목록 한 줄(REQ-WORKOUT-28). 폰 기록과 서버 기록을 세션 ID로 합친 결과다(플랜 S15P31E101-117 결정 3).
 *
 * @property serverId 서버 세션 ID. 서버에 있을 때만 있고 상세를 서버에서 읽을 때 쓴다
 * @property routineName 시작 당시 루틴 이름 사본. null이면 자유 운동
 * @property state 서버에 있으면 [WorkoutSessionState.SAVED], 폰에만 있으면 폰의 전송 상태(D42)
 * @property exerciseCount 완료 세트가 하나 이상인 서로 다른 종목 수(계약 `exerciseCount`). 폰 기록은 같은 규칙으로 센다
 * @property newRecordExercises 이 기록에서 새로 세운 PR 종목 이름. 없으면 빈 목록이다
 */
data class WorkoutRecordSummary(
    val clientId: String,
    val serverId: Long?,
    val routineName: String?,
    val startedAt: Instant,
    val endedAt: Instant,
    val state: WorkoutSessionState,
    val exerciseCount: Int = 0,
    val newRecordExercises: List<String> = emptyList(),
)

/** 한 기간의 기록. [server]는 서버 기록을 함께 읽었는지다(플랜 결정 6) */
data class WorkoutRecordList(
    val items: List<WorkoutRecordSummary>,
    val server: ServerRecordStatus,
)

enum class ServerRecordStatus {
    LOADED,

    /** 연결이 없어 폰 기록만 있다 */
    OFFLINE,

    /** 연결은 됐지만 서버가 실패해 폰 기록만 있다 */
    FAILED,
}

/** 기록 상세 조회 결과(플랜 결정 7) */
sealed interface WorkoutRecordDetail {
    /**
     * 폰 사본 또는 서버 기록. 서버 기록은 상태가 [WorkoutSessionState.SAVED]다.
     * [newRecordExerciseIds]는 이 기록에서 새 PR을 세운 종목 ID다. 알 수 없으면 비어 있다
     */
    data class Found(
        val session: WorkoutSession,
        val totalVolumeKg: Long? = null,
        val newRecordExerciseIds: Set<Long> = emptySet(),
    ) : WorkoutRecordDetail

    data object NotFound : WorkoutRecordDetail

    /** 서버에만 있는 기록인데 연결이 없다 */
    data object Offline : WorkoutRecordDetail

    data object Failed : WorkoutRecordDetail
}
