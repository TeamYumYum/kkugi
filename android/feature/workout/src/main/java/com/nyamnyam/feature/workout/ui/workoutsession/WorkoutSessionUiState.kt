package com.nyamnyam.feature.workout.ui.workoutsession

import com.nyamnyam.feature.workout.data.model.DURATION_RANGE
import com.nyamnyam.feature.workout.data.model.REPS_RANGE
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.data.model.validInt
import com.nyamnyam.feature.workout.data.model.validWeight
import java.time.Instant

/**
 * [WorkoutSessionScreen]이 그리는 불변 상태.
 *
 * @property session 진행 중 세션. 시작할 수 없었으면 null이고 [notice]가 이유다
 * @property input 현재 세트의 입력값. 메모리에만 두고 세트를 완료할 때 실제값으로 저장한다(플랜 결정 19)
 * @property editing 값을 눌러 직접 입력 중인 칸
 * @property selectedCompleted 눌러서 "완료 취소"(완료 세트)나 "되돌리기"(건너뛴 세트)를 보이는 세트
 * @property restOver 화면이 앞에 있는 동안 휴식이 끝났다. 다음 상태 변경 때 사라진다
 * @property saveFailed 진행 상태를 기기에 저장하지 못했다. 스낵바의 다시 시도로 최신 상태를 다시 쓴다
 * @property exerciseSheet "변경" 시트를 연 종목의 순번
 * @property finishSheet 열린 종료 시트
 * @property cancelDialog 열린 취소·폐기 확인 대화상자
 * @property busy 종료나 취소를 저장하는 중이다. 그동안 다른 동작을 받지 않는다
 * @property cancelFailed 운동을 취소(행 삭제)하지 못했다
 * @property exited 종료나 취소를 마쳤다. 화면이 나간다
 * @property finishedClientId 종료로 나갈 때 끝낸 세션 ID. 화면이 완료 화면으로 간다. 취소·폐기면 null이고 운동 홈으로 간다(S15P31E101-102)
 * @property previous 종목 ID별 이전 기록 조회 결과(D30). 키가 없으면 조회 전이나 실패, 값이 null이면 이력 없음이다
 * @property previousPhoneOnlyIds 서버를 못 읽고 이 폰 기록만으로 이전 기록을 고른 종목 ID. 그 종목에 "이 폰 기준"을 표시한다(D30, S15P31E101-379 결정 8·리뷰 F2)
 */
data class WorkoutSessionUiState(
    val isLoading: Boolean = true,
    val session: WorkoutSession? = null,
    val input: SetInput = SetInput(),
    val editing: Set<InputField> = emptySet(),
    val selectedCompleted: SessionPosition? = null,
    val restOver: Boolean = false,
    val notice: WorkoutSessionNotice? = null,
    val saveFailed: Boolean = false,
    val exerciseSheet: Int? = null,
    val finishSheet: FinishSheet? = null,
    val cancelDialog: CancelDialog? = null,
    val busy: Boolean = false,
    val cancelFailed: Boolean = false,
    val exited: Boolean = false,
    val finishedClientId: String? = null,
    val previous: Map<Long, SessionExercise?> = emptyMap(),
    val previousPhoneOnlyIds: Set<Long> = emptySet(),
) {
    val position: SessionPosition? get() = session?.position?.takeIf { currentSet?.status == SetStatus.PENDING }

    val currentExercise: SessionExercise? get() = session?.position?.let { session.exerciseAt(it.exerciseOrder) }

    val currentSet: SessionSet? get() = session?.position?.let { session.setAt(it) }

    /** 현재 세트에 보일 이전 기록(D30, 플랜 S15P31E101-326 결정 3·4·7). 조회 전이나 실패면 null이라 줄을 그리지 않는다 */
    val previousRecord: PreviousRecord?
        get() {
            val set = currentSet ?: return null
            val exerciseId = currentExercise?.exerciseId ?: return null
            if (exerciseId !in previous) return null
            val exercise = previous[exerciseId] ?: return PreviousRecord.First
            val actual =
                exercise.sets
                    .find { it.setNo == set.setNo }
                    ?.takeIf { it.status == SetStatus.COMPLETED }
                    ?.actual ?: return PreviousRecord.NoSet
            return PreviousRecord.Value(exercise, actual)
        }

    /** 현재 종목의 이전 기록을 이 폰 기록만으로 골랐다(-379 리뷰 F2) */
    val previousPhoneOnly: Boolean get() = currentExercise?.exerciseId in previousPhoneOnlyIds

    /** 기록 방식에 쓰는 칸 가운데 범위(D27) 밖인 칸 */
    fun error(field: InputField): Boolean {
        val recordType = currentExercise?.recordType ?: return false
        if (field !in recordType.fields()) return false
        return when (field) {
            InputField.WEIGHT -> !validWeight(input.weightKg, required = true)
            InputField.REPS -> !validInt(input.reps, REPS_RANGE, required = true)
            InputField.DURATION -> !validInt(input.durationSeconds, DURATION_RANGE, required = true)
        }
    }

    /** 완료할 미완료 세트가 있고 입력이 모두 범위 안이다 */
    val canComplete: Boolean get() = position != null && InputField.entries.none { error(it) }
}

/**
 * 종료 시트(REQ-WORKOUT-17, D23). 고를 수 있는 범위의 위 끝은 시트를 연 시각 [openedAt]이다.
 *
 * @property endedAt 고른 종료 시각
 * @property invalid 확정 때 범위를 벗어나 종료하지 않았다
 * @property failed 기기에 종료를 저장하지 못했다. 시트를 연 채 다시 시도한다
 * @property reopened 저장 중 닫기 요청으로 내려간 시트를 다시 띄운 횟수. 화면이 이 값으로 시트를 새로 만든다(리뷰 F2).
 *   `KkugiBottomSheet`는 닫기 요청 전에 이미 시트를 내리고 이를 막는 인자가 없기 때문이다
 */
data class FinishSheet(
    val openedAt: Instant,
    val endedAt: Instant,
    val invalid: Boolean = false,
    val failed: Boolean = false,
    val reopened: Int = 0,
)

/** 이전 기록 표시 셋. [Value.exercise]는 값을 당시 기록 방식·중량 의미로 적기 위한 당시 종목이다(플랜 결정 5) */
sealed interface PreviousRecord {
    data class Value(
        val exercise: SessionExercise,
        val values: SetValues,
    ) : PreviousRecord

    data object NoSet : PreviousRecord

    data object First : PreviousRecord
}

/** EMPTY 완료 세트가 없어 기록 없이 취소한다(D20). DISCARD 완료 세트가 있는 진행 중 운동을 버린다(D41) */
enum class CancelDialog { EMPTY, DISCARD }

/** 화면에 적은 그대로의 입력값. 숫자 검증은 [WorkoutSessionUiState.error]가 한다 */
data class SetInput(
    val weightKg: String = "",
    val reps: String = "",
    val durationSeconds: String = "",
)

enum class InputField { WEIGHT, REPS, DURATION }

/** 기록 방식이 쓰는 입력 칸(D11·D24) */
fun RecordType.fields(): List<InputField> =
    when (this) {
        RecordType.WEIGHT_REPS -> listOf(InputField.WEIGHT, InputField.REPS)
        RecordType.REPS -> listOf(InputField.REPS)
        RecordType.DURATION -> listOf(InputField.DURATION)
    }

/**
 * ALREADY_IN_PROGRESS 다른 시작을 요청했지만 진행 중 세션을 열었다(D19). 나머지는 세션 없이 이유만 보인다.
 * ROUTINE_GONE 사본에 없는 루틴(D50), EXERCISE_UNAVAILABLE 카탈로그 사본에 없는 종목(D33, Q2),
 * START_FAILED 저장이 거절됨(로그아웃 등), NO_ACTIVE 이어 하기를 눌렀지만 진행 중 세션이 없음
 */
enum class WorkoutSessionNotice {
    ALREADY_IN_PROGRESS,
    ROUTINE_GONE,
    EXERCISE_UNAVAILABLE,
    START_FAILED,
    NO_ACTIVE,

    /** 일정에 완료 기록이 이미 있다(D48, S15P31E101-119) */
    SCHEDULE_COMPLETED,

    /** 일정 사본에 없는 일정이다(갱신으로 사라짐) */
    SCHEDULE_GONE,

    /** 홈·일정에서 끝내기·취소를 고른 세션이 아니라 다른 세션이 진행 중이다(S15P31E101-365 리뷰 F1) */
    SESSION_CHANGED,
}

/**
 * 휴식 끝 알림에 필요한 권한 상태(S15P31E101-327 결정 11·12). 알림이 꺼져 있으면 정확한 알람보다 먼저 안내한다.
 * CHANNEL_OFF는 앱 알림은 켜져 있지만 "휴식 알림" 채널만 꺼진 상태다. 안내 문구는 알림 꺼짐과 같고 채널 설정을 연다(리뷰 D)
 */
enum class RestAlertPermission { GRANTED, NOTIFICATION_OFF, CHANNEL_OFF, EXACT_ALARM_OFF }
