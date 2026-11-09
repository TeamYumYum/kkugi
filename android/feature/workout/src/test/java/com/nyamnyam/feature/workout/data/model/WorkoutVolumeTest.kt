package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

class WorkoutVolumeTest {
    @Test
    fun sumsActualCompletedWeightsWithoutDoubling() {
        assertEquals(1825L, volume(set("60", 10), set("60", 10), set("62.5", 10)))
    }

    @Test
    fun ignoresPendingAndSkippedSetsButKeepsCompletedSetsInSkippedExercise() {
        val sets = listOf(set("60", 10), set("90", 10, SetStatus.PENDING), set("90", 10, SetStatus.SKIPPED))
        assertEquals(600L, totalVolumeKg(listOf(exercise(sets).copy(skipped = true))))
    }

    @Test
    fun ignoresMissingActualWeightOrReps() {
        assertEquals(
            0L,
            volume(
                set(null, 10),
                set(null, null).copy(actual = SetValues(durationSeconds = 60)),
                set("60", null),
                set("60", 10).copy(actual = null),
            ),
        )
    }

    @Test
    fun roundsOnlyAfterSummingAllExercises() {
        assertEquals(1L, totalVolumeKg(listOf(exercise(listOf(set("0.25", 1))), exercise(listOf(set("0.25", 1))))))
    }

    /** 합이 0.5보다 작으면 0이다. 무조건 올림으로 바뀌는 회귀를 막는다(리뷰 F2) */
    @Test
    fun roundsDownWhenSumIsBelowHalf() {
        assertEquals(0L, volume(set("0.49", 1)))
    }

    /** 합이 정확히 0.5면 1로 올라간다(리뷰 F2) */
    @Test
    fun roundsUpAtExactlyHalf() {
        assertEquals(1L, volume(set("0.5", 1)))
    }

    @Test
    fun emptyWorkoutHasZeroVolume() {
        assertEquals(0L, totalVolumeKg(emptyList()))
    }

    @Test
    fun doesNotFilterExerciseTypeOrWeightType() {
        val exercise = exercise(listOf(set("20", 8))).copy(recordType = RecordType.DURATION, weightType = WeightType.NONE)
        assertEquals(160L, totalVolumeKg(listOf(exercise)))
    }

    private fun volume(vararg sets: SessionSet) = totalVolumeKg(listOf(exercise(sets.toList())))

    private fun exercise(sets: List<SessionSet>) =
        SessionExercise(1, null, 1, "벤치프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 90, false, sets)

    private fun set(
        weight: String?,
        reps: Int?,
        status: SetStatus = SetStatus.COMPLETED,
    ) = SessionSet(1, null, SetValues(BigDecimal("100"), 20), SetValues(weight?.toBigDecimal(), reps), status, Instant.EPOCH)
}
