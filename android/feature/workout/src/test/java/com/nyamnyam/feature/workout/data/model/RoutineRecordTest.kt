package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant

/** 플랜 S15P31E101-491 T1-T7. 수행 기록을 종목 초안에 반영하는 순수 함수(D51). 완료 화면과 같이 시작 세트 번호로 대응한다 */
class RoutineRecordTest {
    /** 목표 3세트 0kg×10, 휴식 120 */
    private val draft =
        RoutineExerciseDraft(
            routineExerciseId = 1,
            exerciseId = 42,
            recordType = RecordType.WEIGHT_REPS,
            weightType = WeightType.EXTERNAL,
            restSeconds = "120",
            targets = List(3) { SetTargetDraft(weightKg = "0", reps = "10") },
        )

    /** T1 */
    @Test
    fun completedSetsReplaceWeights() {
        val performed = exercise(done(1, 1, "40"), done(2, 2, "42.5"), done(3, 3, "42.5"))

        val applied = draft.applyRecord(performed) { it.originStartSetNo }

        assertEquals(listOf("40", "42.5", "42.5"), applied.targets.map { it.weightKg })
        assertEquals(listOf("10", "10", "10"), applied.targets.map { it.reps })
        assertEquals("120", applied.restSeconds)
    }

    /** T2: 추가 세트는 마지막 목표의 횟수를 복사하고 무게만 넣는다 */
    @Test
    fun extraCompletedSetsAreAppended() {
        val performed = exercise(done(1, 1, "40"), done(2, 2, "40"), done(3, 3, "40"), done(4, null, "40", reps = 8))

        val applied = draft.applyRecord(performed) { it.originStartSetNo }

        assertEquals(4, applied.targets.size)
        assertEquals(SetTargetDraft(weightKg = "40", reps = "10"), applied.targets[3])
    }

    /** T3 */
    @Test
    fun skippedAndPendingSetsKeepTarget() {
        val performed = exercise(done(1, 1, "40"), other(2, 2, SetStatus.SKIPPED), other(3, 3, SetStatus.PENDING))

        val applied = draft.applyRecord(performed) { it.originStartSetNo }

        assertEquals(listOf("40", "0", "0"), applied.targets.map { it.weightKg })
        assertEquals(3, applied.targets.size)
    }

    /** T4: 3번을 건너뛰고 추가한 4번만 완료하면 완료 수가 목표 수를 넘지 않는다(결정 4) */
    @Test
    fun skippedStartSetWithAddedSetKeepsCount() {
        val performed = exercise(done(1, 1, "40"), done(2, 2, "40"), other(3, 3, SetStatus.SKIPPED), done(4, null, "45"))

        val applied = draft.applyRecord(performed) { it.originStartSetNo }

        assertEquals(3, applied.targets.size)
        assertEquals(SetTargetDraft(weightKg = "0", reps = "10"), applied.targets[2])
    }

    /** T5: 부분 수행 뒤 건너뛴 종목(D40) */
    @Test
    fun skippedExerciseIsIgnored() {
        val performed = exercise(done(1, 1, "40"), other(2, 2, SetStatus.SKIPPED), skipped = true)

        assertEquals(draft, draft.applyRecord(performed) { it.originStartSetNo })
    }

    /** T6 */
    @Test
    fun nonWeightTypesOnlyAppendSets() {
        val reps = draft.copy(recordType = RecordType.REPS, weightType = WeightType.NONE, targets = listOf(SetTargetDraft(reps = "12")))
        val duration =
            draft.copy(
                recordType = RecordType.DURATION,
                weightType = WeightType.NONE,
                targets = listOf(SetTargetDraft(durationSeconds = "30")),
            )

        val appliedReps = reps.applyRecord(exercise(done(1, 1, null), done(2, null, null), type = RecordType.REPS)) { it.originStartSetNo }
        val appliedDuration =
            duration.applyRecord(exercise(done(1, 1, null), done(2, null, null), type = RecordType.DURATION)) { it.originStartSetNo }

        assertEquals(List(2) { SetTargetDraft(reps = "12") }, appliedReps.targets)
        assertEquals(List(2) { SetTargetDraft(durationSeconds = "30") }, appliedDuration.targets)
    }

    /** T7 */
    @Test
    fun recordTypeMismatchIsIgnored() {
        val performed = exercise(done(1, 1, null), done(2, 2, null), type = RecordType.REPS)

        assertEquals(draft, draft.applyRecord(performed) { it.originStartSetNo })
    }

    private fun exercise(
        vararg sets: SessionSet,
        skipped: Boolean = false,
        type: RecordType = RecordType.WEIGHT_REPS,
    ) = SessionExercise(
        sortOrder = 1,
        originStartOrder = 1,
        exerciseId = 42,
        exerciseName = "벤치프레스",
        recordType = type,
        weightType = WeightType.EXTERNAL,
        restSeconds = 120,
        skipped = skipped,
        sets = sets.toList(),
    )

    private fun done(
        setNo: Int,
        origin: Int?,
        weight: String?,
        reps: Int = 10,
    ) = SessionSet(
        setNo = setNo,
        originStartSetNo = origin,
        target = SetValues(BigDecimal.ZERO, 10),
        actual = SetValues(weight?.let(::BigDecimal), reps),
        status = SetStatus.COMPLETED,
        completedAt = AT,
    )

    private fun other(
        setNo: Int,
        origin: Int?,
        status: SetStatus,
    ) = SessionSet(setNo, origin, SetValues(BigDecimal.ZERO, 10), null, status, null)

    private companion object {
        val AT: Instant = Instant.parse("2026-11-03T01:00:00Z")
    }
}
