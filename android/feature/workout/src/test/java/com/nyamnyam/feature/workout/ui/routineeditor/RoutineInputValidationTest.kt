package com.nyamnyam.feature.workout.ui.routineeditor

import com.nyamnyam.feature.workout.data.model.DraftError
import com.nyamnyam.feature.workout.data.model.DraftField
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineInputValidationTest {
    /** 반복 횟수는 숫자 세 자리까지만 들어간다(S15P31E101-742) */
    @Test
    fun routineNameKeepsFiftyCodePoints() {
        assertEquals("가".repeat(50), capRoutineName("가".repeat(51)))
        assertEquals("😀".repeat(50), capRoutineName("😀".repeat(51)))
        assertEquals("상체 A", capRoutineName("상체 A"))
    }

    @Test
    fun typingPastFiftyReplacesLastCharacter() {
        val full = "가".repeat(50)
        assertEquals("가".repeat(49) + "나", replaceLastWhenFull(full, full + "나", ::capRoutineName))
        assertEquals("가".repeat(49) + "😀", replaceLastWhenFull(full, full + "😀", ::capRoutineName))
    }

    @Test
    fun repsInputKeepsOnlyThreeDigits() {
        assertEquals("12", repsInput("1a2"))
        assertEquals("55", repsInput("5.5"))
        assertEquals("999", repsInput("99999"))
        assertEquals("", repsInput("-"))
    }

    @Test
    fun sheetUsesSaveRulesForEveryRecordType() {
        listOf(RecordType.WEIGHT_REPS, RecordType.REPS).forEach { type ->
            listOf("0", "5.5", "99999", "").forEach { reps ->
                val exercise = exercise(type, SetTargetDraft(reps = reps))
                assertEquals(listOf(DraftError(DraftField.REPS, 2, 0)), exercise.inputErrors(2))
            }
            listOf("1", "999").forEach { reps ->
                assertTrue(exercise(type, SetTargetDraft(reps = reps)).inputErrors(0).isEmpty())
            }
        }
        assertEquals(
            listOf(DraftError(DraftField.WEIGHT, 0, 0)),
            exercise(RecordType.WEIGHT_REPS, SetTargetDraft(weightKg = "1000.01", reps = "10")).inputErrors(0),
        )
        assertEquals(
            listOf(DraftError(DraftField.DURATION, 0, 0)),
            exercise(RecordType.DURATION, SetTargetDraft(durationSeconds = "86401")).inputErrors(0),
        )
        assertTrue(exercise(RecordType.DURATION, SetTargetDraft(durationSeconds = "86400")).inputErrors(0).isEmpty())
    }

    @Test
    fun sheetErrorsDisappearAsInputBecomesValid() {
        val invalid = exercise(RecordType.REPS, SetTargetDraft(reps = "0"))
        assertEquals(listOf(DraftError(DraftField.REPS, 0, 0)), invalid.inputErrors(0))
        assertTrue(invalid.copy(targets = listOf(SetTargetDraft(reps = "10"))).inputErrors(0).isEmpty())
    }

    private fun exercise(
        type: RecordType,
        target: SetTargetDraft,
    ) = RoutineExerciseDraft(null, 42, type, WeightType.NONE, targets = listOf(target))
}
