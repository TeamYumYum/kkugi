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
