package com.nyamnyam.feature.workout.data.model

import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * 폰의 운동 세션 하나(REQ-WORKOUT-09·15·17·20). 진행 중 상태와 종료 뒤 전송 대기 기록을 함께 표현한다.
 * 필드는 업로드 계약 `WorkoutSessionUploadRequest`와 1:1로 대응한다. 진행 위치와 휴식은 폰에만 있다.
 *
 * @property source 루틴·일정에서 시작했으면 그 출처 사본, 자유 운동이면 null
 * @property startExercises 시작 구성. 시작 뒤 바뀌지 않는다(D50). 자유 운동이면 빈 목록
 * @property performedExercises 현재(종료 뒤에는 종료 당시) 구성
 * @property rejectCode 확인 필요가 된 서버 오류 코드(D43). 그 밖의 상태이거나 코드를 모르면 null
 * @property newRecords 업로드 성공으로 받은 새 기록 목록. 결과를 아직 받지 않았으면 빈 목록이다.
 * @property newBadges 업로드 성공으로 받은 새 배지 목록. 결과를 아직 받지 않았으면 빈 목록이다.
 */
data class WorkoutSession(
    val clientId: String,
    val startedAt: Instant,
    val source: SessionSource?,
    val startExercises: List<SessionExercise>,
    val performedExercises: List<SessionExercise>,
    val position: SessionPosition? = null,
    val rest: SessionRest? = null,
    val state: WorkoutSessionState = WorkoutSessionState.IN_PROGRESS,
    val endedAt: Instant? = null,
    val rejectCode: String? = null,
    val newRecords: List<NewRecordResponse> = emptyList(),
    val newBadges: List<NewBadgeResponse> = emptyList(),
)

/** 진행 중, 그리고 종료 뒤 전송 상태 넷(D42) */
enum class WorkoutSessionState { IN_PROGRESS, PENDING_UPLOAD, UPLOADING, SAVED, NEEDS_ATTENTION }

/** 시작 당시 루틴(과 일정)의 출처 사본. 원본이 나중에 바뀌거나 지워져도 그대로다(D50) */
data class SessionSource(
    val routineId: Long,
    val routineName: String,
    val scheduleId: Long? = null,
    val scheduledDate: LocalDate? = null,
)

/**
 * 구성 안의 종목 하나. 기록 방식·중량 의미·이름은 당시 값이다(D24-D26).
 *
 * @property originStartOrder 종료 구성에서 대응하는 시작 종목의 [sortOrder]. 추가 종목과 시작 구성은 null
 * @property skipped 남은 세트를 건너뛴 종목. 완료 세트는 유지한다(D40)
 */
data class SessionExercise(
    val sortOrder: Int,
    val originStartOrder: Int?,
    val exerciseId: Long,
    val exerciseName: String,
    val recordType: RecordType,
    val weightType: WeightType,
    val restSeconds: Int,
    val skipped: Boolean,
    val sets: List<SessionSet>,
)

/** 세트 하나. [actual]과 [completedAt]은 완료한 세트에만 있다 */
data class SessionSet(
    val setNo: Int,
    val originStartSetNo: Int?,
    val target: SetValues,
    val actual: SetValues?,
    val status: SetStatus,
    val completedAt: Instant?,
)

enum class SetStatus { PENDING, COMPLETED, SKIPPED }

/** 기록 방식에 필요한 값만 있고 나머지는 null이다(D27) */
data class SetValues(
    val weightKg: BigDecimal? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
)

/** 진행 위치. 종료 구성의 종목 순번과 세트 순번이다 */
data class SessionPosition(
    val exerciseOrder: Int,
    val setNo: Int,
)

/**
 * 진행 중 휴식. 종료 시각을 절대 시각으로 둔다. 앱을 다시 열었을 때 지났으면 다시 시작하지 않는다(REQ-WORKOUT-20).
 * [exerciseOrder]·[setNo]는 휴식을 시작한 세트다. 그 세트의 완료를 취소하면 휴식도 취소한다(D39)
 */
data class SessionRest(
    val endsAt: Instant,
    val exerciseOrder: Int,
    val setNo: Int,
) {
    fun isOver(now: Instant): Boolean = !now.isBefore(endsAt)
}
