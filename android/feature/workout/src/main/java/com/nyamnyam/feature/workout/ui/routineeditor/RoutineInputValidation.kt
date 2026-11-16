package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.validate

/** 세트 시트도 저장과 같은 규칙을 쓰되, 다른 종목과 루틴 이름은 검사하지 않는다. */
internal fun RoutineExerciseDraft.inputErrors(exerciseIndex: Int): List<DraftError> =
    RoutineDraft(name = "루틴", exercises = listOf(this))
        .validate()
        .map { it.copy(exerciseIndex = exerciseIndex) }

/** 자판과 붙여 넣기 모두에서 줄 구분 문자를 제거한다. */
internal fun singleLineRoutineName(value: String): String =
    value.filterNot { it == '\n' || it == '\r' || it == '\u0085' || it == '\u2028' || it == '\u2029' }
