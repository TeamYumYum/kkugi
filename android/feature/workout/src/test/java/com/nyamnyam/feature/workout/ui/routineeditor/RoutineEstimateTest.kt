package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 플랜 S15P31E101-645 T6. 세트 수 × (40초 + 휴식)을 5분 단위로 반올림한다(G-DESIGN.md "예상 시간") */
class RoutineEstimateTest {
    @Test
    fun designExampleRoundsToFiveMinutes() {
        // 시안 W3: 5종목 17세트, 휴식 90초 → 17 × 130 = 2,210초 = 36.8분 → 35분
        val draft = RoutineDraft(exercises = listOf(5, 3, 3, 3, 3).map { exercise(sets = it, rest = "90") })

        assertEquals(35, draft.estimatedMinutes())
    }

    @Test
    fun blankOrInvalidRestCountsAsDefault() {
        val blank = RoutineDraft(exercises = listOf(exercise(sets = 10, rest = "")))
        val invalid = RoutineDraft(exercises = listOf(exercise(sets = 10, rest = "abc")))

        // 10 × (40 + 90) = 1,300초 = 21.7분 → 20분
        assertEquals(20, blank.estimatedMinutes())
        assertEquals(20, invalid.estimatedMinutes())
    }

    @Test
    fun noSetsHasNoEstimate() {
        assertNull(RoutineDraft().estimatedMinutes())
        assertNull(RoutineDraft(exercises = listOf(exercise(sets = 0, rest = "90"))).estimatedMinutes())
    }

    @Test
    fun shortRoutineIsAtLeastFiveMinutes() {
        assertEquals(5, RoutineDraft(exercises = listOf(exercise(sets = 1, rest = "0"))).estimatedMinutes())
    }

    private fun exercise(
        sets: Int,
        rest: String,
    ) = RoutineExerciseDraft(null, 42, RecordType.WEIGHT_REPS, WeightType.EXTERNAL, rest, List(sets) { SetTargetDraft("60", "8") })
}
