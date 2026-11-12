package com.nyamnyam.feature.workout.ui.workoutfinish

import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.ui.recordlist.withJosa
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/** 화면 설계 2 W40·W41: 반영 계획의 바뀐 목표와 그대로 둔 것 */
class RoutineApplyPlanTest {
    private fun target(
        no: Int,
        kg: String,
    ) = SetTarget(no, BigDecimal(kg), 10, null)

    private fun routineExercise(
        order: Int,
        id: Long,
        kgs: List<String>,
    ) = RoutineExercise(
        order.toLong(),
        id,
        order,
        90,
        RecordType.WEIGHT_REPS,
        WeightType.EXTERNAL,
        kgs.mapIndexed {
            i,
            kg,
            ->
            target(i + 1, kg)
        },
    )

    private fun performed(
        order: Int,
        id: Long,
        name: String,
        actual: List<String?>,
        skipped: Boolean = false,
        origin: Int? = order,
    ) = SessionExercise(
        order,
        origin,
        id,
        name,
        RecordType.WEIGHT_REPS,
        WeightType.EXTERNAL,
        90,
        skipped,
        actual.mapIndexed { i, kg ->
            SessionSet(
                i + 1,
                i + 1,
                SetValues(BigDecimal("24"), 10),
                kg?.let { SetValues(BigDecimal(it), 10) },
                if (kg != null) SetStatus.COMPLETED else SetStatus.SKIPPED,
                null,
            )
        },
    )

    private val routine =
        Routine(
            1,
            "푸시 데이",
            listOf(
                routineExercise(1, 10, listOf("80", "80")),
                routineExercise(2, 20, listOf("24", "24", "24")),
                routineExercise(3, 30, listOf("12")),
            ),
        )

    private fun session(vararg exercises: SessionExercise) =
        WorkoutSession(
            "s",
            Instant.EPOCH,
            SessionSource(1, "푸시 데이"),
            emptyList(),
            exercises.toList(),
            state = WorkoutSessionState.SAVED,
            endedAt = Instant.EPOCH,
        )

    @Test
    fun changesAndKeptItems() {
        val plan =
            planRoutineApply(
                routine,
                session(
                    performed(1, 10, "벤치프레스", listOf("80", "80")),
                    performed(2, 20, "인클라인 덤벨 프레스", listOf("24", "26", "26.0")),
                    performed(3, 30, "덤벨 플라이", listOf(null), skipped = true),
                ),
            )

        assertEquals(2, plan.matched)
        assertEquals(listOf(RoutineChange("인클라인 덤벨 프레스", 2, "24", "26"), RoutineChange("인클라인 덤벨 프레스", 3, "24", "26")), plan.changes)
        assertEquals(listOf(RoutineKept("덤벨 플라이", emptyList())), plan.kept)
        assertTrue(plan.unchangedOthers)
        assertFalse(plan.addedExercises)
        assertFalse(plan.same)
    }

    @Test
    fun sameWeightsAndAddedExercise() {
        val plan =
            planRoutineApply(
                routine,
                session(
                    performed(1, 10, "벤치프레스", listOf("80", null)),
                    performed(4, 40, "딥스", listOf("0"), origin = null),
                ),
            )

        assertTrue(plan.same)
        assertEquals(listOf(RoutineKept("벤치프레스", listOf(2))), plan.kept)
        assertTrue(plan.addedExercises)
    }

    @Test
    fun josaFollowsBatchim() {
        assertEquals("푸시 데이가", "푸시 데이".withJosa("이", "가"))
        assertEquals("하체 루틴이", "하체 루틴".withJosa("이", "가"))
        assertEquals("딥스는", "딥스".withJosa("은", "는"))
        assertEquals("Leg Day가", "Leg Day".withJosa("이", "가"))
    }
}
