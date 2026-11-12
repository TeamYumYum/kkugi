package com.nyamnyam.feature.workout.data.model

import kotlin.math.roundToInt

/** 세트 하나를 하는 데 드는 시간으로 잡는 값(G-DESIGN.md "예상 시간", 2026-11-11 사용자 결정) */
private const val SET_SECONDS = 40
private const val ROUND_MINUTES = 5
private const val SECONDS_PER_MINUTE = 60.0

/**
 * 루틴의 예상 시간(분). 서버 값이 아니라 기기에서 `세트 수 × (40초 + 그 종목의 세트 사이 휴식)`을 더해 5분 단위로 반올림한다.
 * 세트가 없으면 0이다. 0보다 크지만 반올림이 0이 되면 5분으로 둔다. "약 0분"은 뜻이 없기 때문이다.
 */
fun Routine.estimatedMinutes(): Int = estimatedMinutes(exercises.map { it.targets.size to it.restSeconds.coerceAtLeast(0) })

/**
 * 편집 중인 초안의 예상 시간(분). [Routine.estimatedMinutes]와 같은 규칙이다(S15P31E101-645 W3).
 * 휴식이 비었거나 범위(0~3,600초)를 벗어나면 저장할 때 서버가 넣는 기본값(D37, 90초)으로 센다. 세트가 없으면 0이다.
 */
fun RoutineDraft.estimatedMinutes(): Int =
    estimatedMinutes(
        exercises.map { exercise ->
            exercise.targets.size to
                (exercise.restSeconds.toIntOrNull()?.takeIf { it in REST_RANGE } ?: RoutineExerciseDraft.DEFAULT_REST_SECONDS)
        },
    )

/** (세트 수, 세트 사이 휴식 초) 목록으로 계산한다. 두 수신 타입이 이 함수 하나를 쓴다 */
private fun estimatedMinutes(setsAndRest: List<Pair<Int, Int>>): Int {
    val seconds = setsAndRest.sumOf { (sets, rest) -> sets * (SET_SECONDS + rest) }
    if (seconds <= 0) return 0
    val rounded = (seconds / SECONDS_PER_MINUTE / ROUND_MINUTES).roundToInt() * ROUND_MINUTES
    return rounded.coerceAtLeast(ROUND_MINUTES)
}
