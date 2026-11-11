package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.REST_RANGE
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import kotlin.math.roundToInt

/** 세트 하나를 하는 데 드는 시간(G-DESIGN.md "예상 시간") */
private const val SET_SECONDS = 40
private const val ROUND_MINUTES = 5
private const val SECONDS_PER_MINUTE = 60

/**
 * 루틴의 예상 시간(분). `세트 수 × (40초 + 그 종목의 세트 사이 휴식)`을 더해 5분 단위로 반올림한다(2026-11-11 사용자 결정).
 * 휴식이 비었거나 범위를 벗어나면 서버 기본값(D37, 90초)으로 센다. 세트가 없으면 null이고, 있으면 최소 5분이다.
 */
internal fun RoutineDraft.estimatedMinutes(): Int? {
    val sets = exercises.sumOf { it.targets.size }
    if (sets == 0) return null
    val seconds = exercises.sumOf { exercise -> exercise.targets.size * (SET_SECONDS + exercise.restOrDefault()) }
    val rounded = (seconds.toDouble() / (SECONDS_PER_MINUTE * ROUND_MINUTES)).roundToInt() * ROUND_MINUTES
    return rounded.coerceAtLeast(ROUND_MINUTES)
}

private fun RoutineExerciseDraft.restOrDefault(): Int =
    restSeconds.toIntOrNull()?.takeIf { it in REST_RANGE } ?: RoutineExerciseDraft.DEFAULT_REST_SECONDS
