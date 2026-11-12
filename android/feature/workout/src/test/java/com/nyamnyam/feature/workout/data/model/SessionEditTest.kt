package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/** 플랜 S15P31E101-99의 T1-T8. 진행 중 변경(건너뜀·되돌리기·순서)과 종료 시각 범위의 순수 함수 */
class SessionEditTest {
    private val start = Instant.parse("2026-10-28T10:00:00Z")
    private val firstDone = start.plusSeconds(60)

    /** 벤치 3세트 중 1세트 완료, 1세트가 시작한 휴식 중, 위치 (1, 2) */
    private val bench =
        exercise(1, set(1, SetStatus.COMPLETED, firstDone), set(2, SetStatus.PENDING), set(3, SetStatus.PENDING))
    private val shoulder = exercise(2, set(1, SetStatus.PENDING))
    private val rest = SessionRest(firstDone.plusSeconds(120), 1, 1)

    @Test
    fun skipSet_changesOnlyThatSet() {
        val session = session(bench, position = SessionPosition(1, 2), rest = rest)

        val skipped = session.skipSet(SessionPosition(1, 2))!!

        val sets = skipped.performedExercises.single().sets
        assertEquals(SetStatus.SKIPPED, sets[1].status)
        assertEquals(bench.sets[1].target, sets[1].target)
        assertEquals(bench.sets[0], sets[0])
        assertEquals(bench.sets[2], sets[2])
        assertEquals(SessionPosition(1, 3), skipped.position)
        assertEquals(rest, skipped.rest)
        assertEquals(session.startExercises, skipped.startExercises)
    }

    @Test
    fun skipSet_rejectsNonPendingAndUnskipRestores() {
        val session = session(bench, position = SessionPosition(1, 2))
        val skipped = session.skipSet(SessionPosition(1, 2))!!

        assertNull(session.skipSet(SessionPosition(1, 1)))
        assertNull(skipped.skipSet(SessionPosition(1, 2)))

        val restored = skipped.unskipSet(SessionPosition(1, 2))!!
        assertEquals(session.performedExercises, restored.performedExercises)
        assertNull(session.unskipSet(SessionPosition(1, 3)))
    }

    @Test
    fun skipExercise_keepsCompletedAndSkipsRest() {
        val session = session(bench, shoulder, position = SessionPosition(1, 2))

        val skipped = session.skipExercise(1)!!

        val skippedBench = skipped.performedExercises[0]
        assertTrue(skippedBench.skipped)
        assertEquals(bench.sets[0], skippedBench.sets[0])
        assertEquals(listOf(SetStatus.SKIPPED, SetStatus.SKIPPED), skippedBench.sets.drop(1).map { it.status })
        assertEquals(bench.sets.drop(1).map { it.target }, skippedBench.sets.drop(1).map { it.target })
        assertEquals(shoulder, skipped.performedExercises[1])
        assertEquals(SessionPosition(2, 1), skipped.position)
        assertEquals(session.startExercises, skipped.startExercises)
        assertNull(skipped.skipExercise(1))
    }

    @Test
    fun skipLeavingNoPending_clearsRest() {
        val alone = session(bench, position = SessionPosition(1, 2), rest = rest).skipExercise(1)!!
        assertNull(alone.rest)

        val withOther = session(bench, shoulder, position = SessionPosition(1, 2), rest = rest).skipExercise(1)!!
        assertEquals(rest, withOther.rest)
    }

    @Test
    fun unskipExercise_restoresPendingKeepsCompleted() {
        val skipped = session(bench, shoulder, position = SessionPosition(1, 2)).skipExercise(1)!!

        val restored = skipped.unskipExercise(1)!!

        val restoredBench = restored.performedExercises[0]
        assertFalse(restoredBench.skipped)
        assertEquals(bench.sets, restoredBench.sets)
        assertEquals(SessionPosition(2, 1), restored.position)
        assertNull(restored.unskipExercise(1))
    }

    @Test
    fun skippedExercise_staysValid() {
        val skipped = session(bench, shoulder, position = SessionPosition(1, 2)).skipExercise(1)!!

        assertEquals(skipped, skipped.addSet(1))

        val reverted = skipped.uncompleteSet(SessionPosition(1, 1))!!
        val set = reverted.performedExercises[0].sets[0]
        assertEquals(SetStatus.SKIPPED, set.status)
        assertNull(set.actual)
        assertNull(set.completedAt)
        assertTrue(reverted.performedExercises[0].sets.none { it.status == SetStatus.PENDING })
        assertEquals(skipped.position, reverted.position)
    }

    @Test
    fun moveExercise_swapsAndRemapsPositionAndRest() {
        val a =
            exercise(
                1,
                set(1, SetStatus.COMPLETED, firstDone),
                set(2, SetStatus.COMPLETED, firstDone.plusSeconds(60)),
                set(3, SetStatus.PENDING),
            )
        val b = exercise(2, set(1, SetStatus.PENDING))
        val aRest = SessionRest(firstDone.plusSeconds(180), 1, 2)
        val session = session(a, b, position = SessionPosition(1, 3), rest = aRest)

        val moved = session.moveExercise(1, up = false)

        assertEquals(listOf(b.copy(sortOrder = 1), a.copy(sortOrder = 2)), moved.performedExercises)
        assertEquals(listOf(2, 1), moved.performedExercises.map { it.originStartOrder })
        assertEquals(SessionPosition(2, 3), moved.position)
        assertEquals(SessionRest(aRest.endsAt, 2, 2), moved.rest)
        assertEquals(session.startExercises, moved.startExercises)
        assertNull(moved.uncompleteSet(SessionPosition(2, 2))!!.rest)

        assertEquals(session, session.moveExercise(1, up = true))
        assertEquals(session, session.moveExercise(2, up = false))
    }

    @Test
    fun endTimeRange_andValidation() {
        val lastDone = Instant.parse("2026-10-28T10:50:30Z")
        val now = Instant.parse("2026-10-28T12:00:00Z")
        val session = session(exercise(1, set(1, SetStatus.COMPLETED, lastDone), set(2, SetStatus.PENDING)))

        assertEquals(lastDone..now, session.endTimeRange(now))
        assertEquals(start..now, session(bench.copy(sets = bench.sets.drop(1))).endTimeRange(now))
        assertFalse(session.validEndTime(lastDone.minusSeconds(1), now))
        assertFalse(session.validEndTime(now.plusSeconds(1), now))
        assertFalse(session.validEndTime(start.minusSeconds(60), now))
        assertTrue(session.validEndTime(lastDone, now))
        assertTrue(session.validEndTime(now, now))
    }

    /** 플랜 S15P31E101-642 T6. 루틴 세트는 목표를 남긴 건너뜀, 더한 세트는 제거, 마지막 남은 세트와 건너뛴 세트는 거절이다 */
    @Test
    fun removeSet_keepsPlannedTargetAndDropsAdded() {
        val added = SessionSet(4, null, SetValues(BigDecimal("60"), 8), null, SetStatus.PENDING, null)
        val session = session(bench.copy(sets = bench.sets + added), position = SessionPosition(1, 2), rest = rest)

        val dropped = session.removeSet(SessionPosition(1, 4))!!
        assertEquals(
            listOf(1, 2, 3),
            dropped.performedExercises
                .single()
                .sets
                .map { it.setNo },
        )
        assertEquals(rest, dropped.rest)

        val skipped = dropped.removeSet(SessionPosition(1, 1))!!
        val first = skipped.performedExercises.single().sets[0]
        assertEquals(SetStatus.SKIPPED, first.status)
        assertEquals(bench.sets[0].target, first.target)
        assertNull(first.actual)
        assertNull(skipped.rest)
        assertEquals(SessionPosition(1, 2), skipped.position)
        assertEquals(session.startExercises, skipped.startExercises)

        assertNull(skipped.removeSet(SessionPosition(1, 1)))
        val oneLeft = skipped.removeSet(SessionPosition(1, 3))!!
        assertNull(oneLeft.removeSet(SessionPosition(1, 2)))
    }

    /** 플랜 S15P31E101-642 T9. 휴식은 15초씩 바뀌고, 0초 이하로 줄지 않으며 남은 3,600초를 넘지 않는다 */
    @Test
    fun adjustRest_stepsAndBounds() {
        val now = firstDone
        val session = session(bench, position = SessionPosition(1, 2), rest = SessionRest(now.plusSeconds(20), 1, 1))

        val shorter = session.adjustRest(up = false, now = now)
        assertEquals(now.plusSeconds(5), shorter.rest!!.endsAt)
        assertFalse(shorter.rest!!.canShorten(now))
        assertEquals(shorter, shorter.adjustRest(up = false, now = now))
        assertEquals(now.plusSeconds(35), session.adjustRest(up = true, now = now).rest!!.endsAt)

        val long = session.copy(rest = SessionRest(now.plusSeconds(3595), 1, 1)).adjustRest(up = true, now = now)
        assertEquals(now.plusSeconds(3600), long.rest!!.endsAt)
        assertFalse(long.rest!!.canExtend(now))
    }

    private fun session(
        vararg exercises: SessionExercise,
        position: SessionPosition? = null,
        rest: SessionRest? = null,
    ) = WorkoutSession(
        clientId = "c",
        startedAt = start,
        source = null,
        startExercises = exercises.map { it.copy(originStartOrder = null) },
        performedExercises = exercises.toList(),
        position = position,
        rest = rest,
    )

    private fun exercise(
        order: Int,
        vararg sets: SessionSet,
    ) = SessionExercise(order, order, 40L + order, "종목 $order", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 120, false, sets.toList())

    private fun set(
        setNo: Int,
        status: SetStatus,
        completedAt: Instant? = null,
    ) = SessionSet(
        setNo = setNo,
        originStartSetNo = setNo,
        target = SetValues(BigDecimal("60"), 8),
        actual = if (status == SetStatus.COMPLETED) SetValues(BigDecimal("62.5"), 7) else null,
        status = status,
        completedAt = completedAt,
    )
}
