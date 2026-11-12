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
import com.nyamnyam.feature.workout.data.model.completedCount
import com.nyamnyam.feature.workout.data.model.exerciseAt
import com.nyamnyam.feature.workout.data.model.plannedCount
import com.nyamnyam.feature.workout.data.model.setAt
import com.nyamnyam.feature.workout.data.model.skipExercise
import com.nyamnyam.feature.workout.data.model.validInt
import com.nyamnyam.feature.workout.data.model.validWeight
import java.math.BigDecimal
import java.time.Instant

/**
 * [WorkoutSessionScreen]이 그리는 불변 상태.
 *
 * @property session 진행 중 세션. 시작할 수 없었으면 null이고 [notice]가 이유다
 * @property input 현재 세트의 입력값. 메모리에만 두고 세트를 완료할 때 실제값으로 저장한다(플랜 결정 19)
 * @property weightStep 무게 휠 한 칸의 폭(D28). 휠 아래 나눔 단추로 고른다(S15P31E101-642)
 * @property viewedExercise 진행 위치가 아닌 종목을 보는 중이면 그 순번. null이면 진행 위치의 종목을 보인다
 * @property exerciseList 종목 목록 시트가 열려 있다(W5′b)
 * @property exerciseDone 한 종목을 다 마쳐 다음 종목으로 넘어갔다는 알림(W13). 화면이 띄운 뒤 지운다
 * @property addedSet 방금 더한 세트. 화면이 잠깐 옅은 바탕으로 표시한다(W11)
 * @property editingSet 끝낸 세트를 고치는 창(W5′-2). 값은 저장을 누를 때만 세션에 반영한다
 * @property skipConfirm 끝낸 세트가 있는 종목을 건너뛰기 전에 묻는 확인의 종목 순번(W5′-4)
 * @property toast 잠깐 띄울 알림. 완료 취소(W5′-3)와 바로 건너뛴 종목의 되돌리기(W5′-4)다
 * @property restOver 화면이 앞에 있는 동안 휴식이 끝났다. 다음 상태 변경 때 사라진다
 * @property restEnded 화면을 떠나 있던 사이 끝난 휴식의 끝 시각. 휴식 끝 화면(W6′-2)을 보인다. 다음 상태 변경 때 사라진다
 * @property saveFailed 진행 상태를 기기에 저장하지 못했다. 스낵바의 다시 시도로 최신 상태를 다시 쓴다
 * @property finishSheet 열린 끝내기 전 확인 화면(W31)과 끝난 시각
 * @property cancelDialog 열린 취소·폐기 확인 대화상자
 * @property busy 종료나 취소를 저장하는 중이다. 그동안 다른 동작을 받지 않는다
 * @property cancelFailed 운동을 취소(행 삭제)하지 못했다
 * @property exited 종료나 취소를 마쳤다. 화면이 나간다
 * @property finishedClientId 종료로 나갈 때 끝낸 세션 ID. 화면이 완료 화면으로 간다. 취소·폐기면 null이고 운동 홈으로 간다(S15P31E101-102)
 * @property previous 종목 ID별 이전 기록 조회 결과(D30). 키가 없으면 조회 전이나 실패, 값이 null이면 이력 없음이다
 * @property catalogMissing 빈 운동인데 운동 목록 사본을 한 번도 받지 못했다. "종목 추가"를 막고 최초 연결을 안내한다(W26, D34)
 * @property previousPhoneOnlyIds 서버를 못 읽고 이 폰 기록만으로 이전 기록을 고른 종목 ID. 그 종목에 "이 폰 기준"을 표시한다(D30, S15P31E101-379 결정 8·리뷰 F2)
 */
data class WorkoutSessionUiState(
    val isLoading: Boolean = true,
    val session: WorkoutSession? = null,
    val input: SetInput = SetInput(),
    val weightStep: BigDecimal = DEFAULT_WEIGHT_STEP,
    val viewedExercise: Int? = null,
    val exerciseList: Boolean = false,
    val exerciseDone: ExerciseDone? = null,
    val addedSet: SessionPosition? = null,
    val editingSet: SetEdit? = null,
    val skipConfirm: Int? = null,
    val toast: SessionToast? = null,
    val restOver: Boolean = false,
    val restEnded: Instant? = null,
    val notice: WorkoutSessionNotice? = null,
    val saveFailed: Boolean = false,
    val finishSheet: FinishSheet? = null,
    val cancelDialog: CancelDialog? = null,
    val busy: Boolean = false,
    val cancelFailed: Boolean = false,
    val exited: Boolean = false,
    val finishedClientId: String? = null,
    val previous: Map<Long, SessionExercise?> = emptyMap(),
    val previousPhoneOnlyIds: Set<Long> = emptySet(),
    val catalogMissing: Boolean = false,
) {
    val position: SessionPosition? get() = session?.position?.takeIf { currentSet?.status == SetStatus.PENDING }

    val currentExercise: SessionExercise? get() = session?.position?.let { session.exerciseAt(it.exerciseOrder) }

    val currentSet: SessionSet? get() = session?.position?.let { session.setAt(it) }

    /** 화면에 보이는 종목. 다른 종목을 보는 중이 아니면 진행 위치의 종목이다(S15P31E101-642) */
    val displayedExercise: SessionExercise?
        get() = viewedExercise?.let { order -> session?.exerciseAt(order) } ?: currentExercise

    /** 진행 위치가 아닌 종목을 보는 중이다. 이때는 세트를 완료하지 않는다(S15P31E101-515) */
    val viewingOther: Boolean get() = displayedExercise != null && displayedExercise?.sortOrder != currentExercise?.sortOrder

    /** 완료 세트 수 / 예정 세트 수(건너뛴 세트 제외). 진행 막대에 쓴다 */
    val progress: Float
        get() {
            val planned = session?.plannedCount() ?: 0
            return if (planned == 0) 0f else (session?.completedCount() ?: 0).toFloat() / planned
        }

    /** 고치는 중인 세트의 종목 */
    val editingExercise: SessionExercise? get() = editingSet?.let { session?.exerciseAt(it.position.exerciseOrder) }

    /** 고치기 창의 칸 가운데 범위(D27) 밖인 칸 */
    fun editError(field: InputField): Boolean {
        val edit = editingSet ?: return false
        return inputError(editingExercise?.recordType ?: return false, edit.input, field)
    }

    /** 고친 값이 모두 범위 안이라 저장할 수 있다 */
    val canSaveEdit: Boolean get() = editingSet != null && editingExercise != null && InputField.entries.none { editError(it) }

    /** 건너뛰기 확인(W5′-4)의 숫자들. 확인이 열려 있지 않거나 건너뛸 수 없으면 null이다 */
    val skipSummary: SkipSummary?
        get() {
            val order = skipConfirm ?: return null
            val session = session ?: return null
            val exercise = session.exerciseAt(order) ?: return null
            val skipped = session.skipExercise(order) ?: return null
            val next = skipped.position?.takeIf { skipped.setAt(it)?.status == SetStatus.PENDING }
            return SkipSummary(
                exerciseName = exercise.exerciseName,
                completed = exercise.sets.count { it.status == SetStatus.COMPLETED },
                pending = exercise.sets.count { it.status == SetStatus.PENDING },
                nextExerciseName = next?.let { skipped.exerciseAt(it.exerciseOrder)?.exerciseName },
            )
        }

    /** 지금 세트 입력과 지난 기록의 차이. 지난 값이 없거나 입력이 범위 밖이면 null이다 */
    val previousDiff: RecordDiff?
        get() {
            val record = previousRecord as? PreviousRecord.Value ?: return null
            val exercise = currentExercise ?: return null
            if (record.exercise.recordType != exercise.recordType || InputField.entries.any { error(it) }) return null
            val previous = record.values
            val weight = input.weightKg.toBigDecimalOrNull()?.let { now -> previous.weightKg?.let { now - it } }
            val reps = input.reps.toIntOrNull()?.let { now -> previous.reps?.let { now - it } }
            val duration = input.durationSeconds.toIntOrNull()?.let { now -> previous.durationSeconds?.let { now - it } }
            val fields = exercise.recordType.fields()
            return RecordDiff(
                weightKg = weight?.takeIf { InputField.WEIGHT in fields && it.signum() != 0 },
                reps = reps?.takeIf { InputField.REPS in fields && it != 0 },
                durationSeconds = duration?.takeIf { InputField.DURATION in fields && it != 0 },
            )
        }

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
        return inputError(recordType, input, field)
    }

    /** 완료할 미완료 세트가 있고 입력이 모두 범위 안이다 */
    val canComplete: Boolean get() = position != null && InputField.entries.none { error(it) }
}

/**
 * 끝내기 전 확인 화면(W31, REQ-WORKOUT-17, D23). 고를 수 있는 끝난 시각 범위의 위 끝은 화면을 연 시각 [openedAt]이다.
 *
 * @property endedAt 고른 종료 시각
 * @property invalid 확정 때 범위를 벗어나 종료하지 않았다
 * @property failed 기기에 종료를 저장하지 못했다. 화면을 연 채 다시 시도한다
 * @property endTimePicker 끝난 시각을 고르는 창(W32)이 열려 있다
 * @property pickerFrom 창을 열 때의 끝난 시각. 창을 그냥 닫으면 이 값으로 되돌린다(S15P31E101-663)
 */
data class FinishSheet(
    val openedAt: Instant,
    val endedAt: Instant,
    val invalid: Boolean = false,
    val failed: Boolean = false,
    val endTimePicker: Boolean = false,
    val pickerFrom: Instant? = null,
)

/** 끝낸 세트를 고치는 창(W5′-2). [input]은 그 세트의 실제값으로 채워 열고 휠로 바꾼다 */
data class SetEdit(
    val position: SessionPosition,
    val input: SetInput,
)

/** W5′-4 "남은 M세트를 건너뛸까요?"의 값. [nextExerciseName]은 건너뛴 뒤 할 종목이며 남은 세트가 없으면 null이다 */
data class SkipSummary(
    val exerciseName: String,
    val completed: Int,
    val pending: Int,
    val nextExerciseName: String?,
)

/** 잠깐 띄울 알림. [id]가 달라야 같은 문구도 다시 띄운다 */
sealed interface SessionToast {
    val id: Long

    /** W5′-3 "N세트 완료를 취소했어요". [restStopped]면 그 세트가 시작한 휴식도 멈췄다(D39) */
    data class Uncompleted(
        override val id: Long,
        val setNumber: Int,
        val restStopped: Boolean,
    ) : SessionToast

    /**
     * 끝낸 세트가 없는 종목을 묻지 않고 건너뛰었다(W5′-4). 알림의 "되돌리기"가 건너뜀을 되돌린다.
     * [previousPosition]은 건너뛰기 전 진행 위치가 이 종목에 있었을 때의 위치다. 되돌리면 그 세트로 돌아간다
     */
    data class Skipped(
        override val id: Long,
        val exerciseOrder: Int,
        val exerciseName: String,
        val previousPosition: SessionPosition? = null,
    ) : SessionToast
}

/** 이전 기록 표시 셋. [Value.exercise]는 값을 당시 기록 방식·중량 의미로 적기 위한 당시 종목이다(플랜 결정 5) */
sealed interface PreviousRecord {
    data class Value(
        val exercise: SessionExercise,
        val values: SetValues,
    ) : PreviousRecord

    data object NoSet : PreviousRecord

    data object First : PreviousRecord
}

/** 화면에 보이는 세트(건너뛴 세트 제외)와 1부터 다시 매긴 번호(W16) */
fun SessionExercise.visibleSets(): List<IndexedValue<SessionSet>> =
    sets
        .filter { it.status != SetStatus.SKIPPED }
        .sortedBy { it.setNo }
        .withIndex()
        .map { IndexedValue(it.index + 1, it.value) }

/** 지난 기록 대비 차이. 모두 null이면 "같아요"다 */
data class RecordDiff(
    val weightKg: BigDecimal? = null,
    val reps: Int? = null,
    val durationSeconds: Int? = null,
) {
    val same: Boolean get() = weightKg == null && reps == null && durationSeconds == null
}

/** W13 "벤치프레스 5세트를 마쳤어요". [id]가 달라야 같은 문구도 다시 띄운다 */
data class ExerciseDone(
    val id: Long,
    val exerciseName: String,
    val completedSets: Int,
)

/** 무게 휠 한 칸의 폭(D28, S15P31E101-642) */
val WEIGHT_STEPS: List<BigDecimal> = listOf(BigDecimal("1.25"), BigDecimal("2.5"), BigDecimal("5"), BigDecimal("10"))
val DEFAULT_WEIGHT_STEP: BigDecimal = BigDecimal("2.5")

/**
 * EMPTY 끝낸 세트 없이 "끝내기"를 눌러 기록 없이 취소한다(D20, W30). EMPTY_CANCEL 끝낸 세트 없이 "운동 취소"를 골랐다.
 * DISCARD 끝낸 세트가 있는 진행 중 운동을 버린다(D41, W28)
 */
enum class CancelDialog { EMPTY, EMPTY_CANCEL, DISCARD }

/** 화면에 적은 그대로의 입력값. 숫자 검증은 [WorkoutSessionUiState.error]가 한다 */
data class SetInput(
    val weightKg: String = "",
    val reps: String = "",
    val durationSeconds: String = "",
)

enum class InputField { WEIGHT, REPS, DURATION }

/** [recordType]이 쓰는 칸 가운데 [input]이 범위(D27) 밖인가 */
private fun inputError(
    recordType: RecordType,
    input: SetInput,
    field: InputField,
): Boolean {
    if (field !in recordType.fields()) return false
    return when (field) {
        InputField.WEIGHT -> !validWeight(input.weightKg, required = true)
        InputField.REPS -> !validInt(input.reps, REPS_RANGE, required = true)
        InputField.DURATION -> !validInt(input.durationSeconds, DURATION_RANGE, required = true)
    }
}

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
