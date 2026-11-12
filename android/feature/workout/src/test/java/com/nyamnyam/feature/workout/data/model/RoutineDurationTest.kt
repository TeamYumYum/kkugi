package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-641 T1, S15P31E101-645 T6. 예상 시간은 `세트 수 × (40초 + 휴식)`을 5분 단위로 반올림한다(G-DESIGN.md "예상 시간") */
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

    /** 플랜 S15P31E101-645 T6. 편집 초안도 같은 함수로 센다. 시안 W3: 5종목 17세트, 휴식 90초 → 2,210초 = 36.8분 → 35분 */
    @Test
    fun draftUsesSameRule() {
        val draft = RoutineDraft(exercises = listOf(5, 3, 3, 3, 3).map { draftExercise(sets = it, rest = "90") })

        assertEquals(35, draft.estimatedMinutes())
    }

    /** 휴식이 비었거나 범위 밖이면 기본 90초(D37)로 센다. 10 × (40 + 90) = 1,300초 = 21.7분 → 20분 */
    @Test
    fun draftBlankOrInvalidRestCountsAsDefault() {
        assertEquals(20, RoutineDraft(exercises = listOf(draftExercise(sets = 10, rest = ""))).estimatedMinutes())
        assertEquals(20, RoutineDraft(exercises = listOf(draftExercise(sets = 10, rest = "abc"))).estimatedMinutes())
        assertEquals(20, RoutineDraft(exercises = listOf(draftExercise(sets = 10, rest = "4000"))).estimatedMinutes())
    }

    /** 세트가 없으면 0이고, 세트가 있으면 최소 5분이다 */
    @Test
    fun draftWithoutSetsIsZeroAndShortIsFiveMinutes() {
        assertEquals(0, RoutineDraft().estimatedMinutes())
        assertEquals(0, RoutineDraft(exercises = listOf(draftExercise(sets = 0, rest = "90"))).estimatedMinutes())
        assertEquals(5, RoutineDraft(exercises = listOf(draftExercise(sets = 1, rest = "0"))).estimatedMinutes())
    }

    private fun draftExercise(
        sets: Int,
        rest: String,
    ) = RoutineExerciseDraft(null, 42, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, rest, List(sets) { SetTargetDraft("60", "8") })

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
