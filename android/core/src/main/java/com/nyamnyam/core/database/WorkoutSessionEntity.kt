package com.nyamnyam.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 폰의 운동 세션 한 행(REQ-WORKOUT-09·15·17·20, D36-D43·D50, 2.9장 회원 귀속). ADR-03: 폰 Room은 Workout만 가진다.
 * 진행 중 상태와 종료 뒤 전송 대기 기록을 같은 행이 표현한다. 세트 완료 한 번은 이 행 하나의 UPDATE다(플랜 S15P31E101-112 결정 1).
 * 종목·세트 트리는 계약 `WorkoutSessionExerciseRequest` 목록을 `NetworkJson`으로 직렬화해 두 칸에 둔다. 업로드(-100)가 손실 없이 바꾸기 위해서다.
 *
 * @property clientId 기기가 만든 UUID. 업로드 멱등 키다
 * @property memberId 소유 회원 ID. 모든 조회는 이 값으로 거른다. 다른 회원의 행은 보이지 않고 올라가지 않는다(Q27)
 * @property state `IN_PROGRESS`, `PENDING_UPLOAD`, `UPLOADING`, `SAVED`, `NEEDS_ATTENTION`(D42). 취소한 진행 중 세션은 행을 지운다(D41)
 * @property startedAt 시작 시각. 계약과 같은 `+09:00` 오프셋 문자열이며 세트 완료 시각과 같은 정밀도를 보존한다. 같은 오프셋이라 문자열 순서가 시각 순서다
 * @property endedAt 종료 시각. [startedAt]과 같은 형식이다. 밀리초로 자르면 같은 순간의 완료 시각보다 앞설 수 있다(리뷰 F1)
 * @property scheduledDate 시작 당시 일정 예정일 사본(ISO 날짜)
 * @property startExercises 시작 구성 JSON. 시작 때 한 번 쓰고 바꾸지 않는다(D50). 자유 운동이면 `[]`
 * @property performedExercises 종료 당시(진행 중에는 현재) 구성 JSON
 * @property currentExerciseOrder 진행 위치의 종목 순번. 종료 구성의 `sortOrder`
 * @property restEndsAtEpochMillis 휴식 종료 절대 시각. 복귀 때 지났으면 휴식은 끝난 상태다(REQ-WORKOUT-20)
 * @property restExerciseOrder 휴식을 시작한 세트의 종목 순번. 그 세트의 완료를 취소하면 휴식도 취소한다(D39)
 * @property rejectCode 업로드가 확인 필요가 된 서버 오류 코드(D43, S15P31E101-341). 확인 필요가 아니거나 코드를 모르면 null
 * @property newRecords 업로드 응답의 새 기록 목록 JSON. 결과를 아직 받지 않았으면 null이다.
 * @property newBadges 업로드 응답의 새 뱃지 목록 JSON. 결과를 아직 받지 않았으면 null이다.
 */
@Entity(tableName = "workout_session", indices = [Index("memberId", "state")])
data class WorkoutSessionEntity(
    @PrimaryKey val clientId: String,
    val memberId: Long,
    val state: String,
    val startedAt: String,
    val endedAt: String?,
    val routineId: Long?,
    val scheduleId: Long?,
    val scheduledDate: String?,
    val routineName: String?,
    val startExercises: String,
    val performedExercises: String,
    val currentExerciseOrder: Int?,
    val currentSetNo: Int?,
    val restEndsAtEpochMillis: Long?,
    val restExerciseOrder: Int?,
    val restSetNo: Int?,
    val rejectCode: String? = null,
    val newRecords: String? = null,
    val newBadges: String? = null,
)
