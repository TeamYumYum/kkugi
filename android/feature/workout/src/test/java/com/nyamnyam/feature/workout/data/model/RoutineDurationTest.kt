package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-641 T1. 예상 시간은 `세트 수 × (40초 + 휴식)`을 5분 단위로 반올림한다(G-DESIGN.md "예상 시간") */
class RoutineDurationTest {
    @Test
    fun roundsToFiveMinutes() {
        // 5종목 × 3세트 × (40 + 60)초 = 1,500초 = 25분
        assertEquals(25, routine(List(5) { exercise(sets = 3, rest = 60) }).estimatedMinutes())
        // 1세트 × 40초는 반올림하면 0분이지만 "약 0분"은 뜻이 없으므로 5분이다
        assertEquals(5, routine(listOf(exercise(sets = 1, rest = 0))).estimatedMinutes())
        // 세트가 없으면 0분이라 화면이 숨긴다
        assertEquals(0, routine(emptyList()).estimatedMinutes())
        // 15세트 × 130초 = 1,950초 = 32.5분은 경계에서 올림해 35분이다
        assertEquals(35, routine(List(5) { exercise(sets = 3, rest = 90) }).estimatedMinutes())
        // 27.4분(1,644초)은 25분으로 내린다: 12세트 × 137초
        assertEquals(25, routine(List(4) { exercise(sets = 3, rest = 97) }).estimatedMinutes())
    }

    private fun routine(exercises: List<RoutineExercise>) = Routine(1, "루틴", exercises)

    private fun exercise(
        sets: Int,
        rest: Int,
    ) = RoutineExercise(
        routineExerciseId = 1,
        exerciseId = 1,
        sortOrder = 1,
        restSeconds = rest,
        recordType = RecordType.REPS,
        weightType = WeightType.NONE,
        targets = List(sets) { SetTarget(it + 1, null, 10, null) },
    )
}
