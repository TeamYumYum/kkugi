package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.NAME_MAX_CODE_POINTS
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.validate

/** 세트 시트도 저장과 같은 규칙을 쓰되, 다른 종목과 루틴 이름은 검사하지 않는다. */
internal fun RoutineExerciseDraft.inputErrors(exerciseIndex: Int): List<DraftError> =
    RoutineDraft(name = "루틴", exercises = listOf(this))
        .validate()
        .map { it.copy(exerciseIndex = exerciseIndex) }

/** 반복 횟수는 숫자만, 세 자리(최대 999)까지 받는다. 붙여 넣은 글자도 거른다(S15P31E101-742) */
internal fun repsInput(value: String): String = value.filter(Char::isDigit).take(REPS_DIGITS)

private const val REPS_DIGITS = 3

/** 루틴 이름은 50자(코드 포인트)를 넘는 글자를 버린다(S15P31E101-742) */
internal fun capRoutineName(value: String): String =
    if (value.codePointCount(0, value.length) <= NAME_MAX_CODE_POINTS) {
        value
    } else {
        value.substring(0, value.offsetByCodePoints(0, NAME_MAX_CODE_POINTS))
    }

/** 자판과 붙여 넣기 모두에서 줄 구분 문자를 제거한다. */
internal fun singleLineRoutineName(value: String): String =
    value.filterNot { it == '\n' || it == '\r' || it == '\u0085' || it == '\u2028' || it == '\u2029' }

/**
 * 한도를 넘는 입력을 정리한다. 끝에 이어 친 글자면 마지막 글자를 새 글자로 바꿔, 막힌 동안에도 친 것이 보이게 한다.
 * 붙여 넣기처럼 끝에 이어 친 것이 아니면 한도까지 자른다(S15P31E101-742).
 */
internal fun replaceLastWhenFull(
    old: String,
    raw: String,
    cap: (String) -> String,
): String {
    val capped = cap(raw)
    if (capped == raw) return raw
    if (old.isEmpty() || raw.length <= old.length || !raw.startsWith(old)) return capped
    val typed = raw.substring(raw.offsetByCodePoints(raw.length, -1))
    val replaced = old.substring(0, old.offsetByCodePoints(old.length, -1)) + typed
    return if (cap(replaced) == replaced) replaced else capped
}
