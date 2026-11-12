package com.nyamnyam.feature.workout.data.model

import java.time.Instant

/**
 * 운동별 기록(화면 설계 2 W53-W57, REQ-WORKOUT-29)의 재료가 되는 끝낸 기록 하나. 종목별 서버 집계 API가 없어 폰이 기록 상세로 직접 센다.
 *
 * @property serverId 서버에 저장된 기록이면 서버 세션 ID. 폰에만 있으면 null
 * @property exercises 종료 당시 구성(`performedExercises`)
 * @property newRecordExerciseIds 이 기록에서 새 PR을 세운 종목 ID. 모르면 비어 있다
 */
data class PerformedRecord(
    val clientId: String,
    val serverId: Long?,
    val startedAt: Instant,
    val endedAt: Instant,
    val exercises: List<SessionExercise>,
    val newRecordExerciseIds: Set<Long> = emptySet(),
)

/**
 * 운동별 기록을 셀 끝낸 기록 묶음. 종료 시각 내림차순이다.
 *
 * @property serverChecked 서버 기록 목록을 읽었는가. 거짓이면 이 폰 기록만 셌다
 * @property truncated 서버에만 있는 기록이 많아 오래된 일부의 상세를 읽지 않았다
 */
data class ExerciseHistory(
    val records: List<PerformedRecord>,
    val serverChecked: Boolean,
    val truncated: Boolean = false,
)
