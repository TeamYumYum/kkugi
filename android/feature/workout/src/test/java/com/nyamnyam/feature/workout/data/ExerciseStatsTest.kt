package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.generated.model.PersonalRecordResponse
import com.nyamnyam.feature.workout.data.model.ExerciseHistory
import com.nyamnyam.feature.workout.data.model.PerformedRecord
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/** 운동별 기록(화면 설계 2 W53-W57)의 계산. 끝낸 세트만 세고 같은 날은 합친다 */
class ExerciseStatsTest {
    private fun set(
        no: Int,
        kg: String?,
        reps: Int,
        status: SetStatus = SetStatus.COMPLETED,
    ) = SessionSet(
        no,
        no,
        SetValues(kg?.let(::BigDecimal), reps),
        SetValues(kg?.let(::BigDecimal), reps).takeIf {
            status ==
                SetStatus.COMPLETED
        },
        status,
        null,
    )

    private fun exercise(
        id: Long,
        name: String,
        sets: List<SessionSet>,
        type: RecordType = RecordType.WEIGHT_REPS,
    ) = SessionExercise(1, 1, id, name, type, WeightType.EXTERNAL, 90, false, sets)

    private fun record(
        id: String,
        ended: String,
        vararg exercises: SessionExercise,
        serverId: Long? = null,
    ) = PerformedRecord(id, serverId, Instant.parse(ended), Instant.parse(ended), exercises.toList())

    private val history =
        ExerciseHistory(
            listOf(
                record(
                    "c",
                    "2026-10-27T11:00:00Z",
                    exercise(1, "벤치프레스", listOf(set(1, "80", 8), set(2, "82.5", 8), set(3, "90", 8, SetStatus.SKIPPED))),
                    serverId = 27,
                ),
                record("b2", "2026-10-21T12:00:00Z", exercise(1, "벤치프레스", listOf(set(1, "70", 10)))),
                record(
                    "b1",
                    "2026-10-21T01:00:00Z",
                    exercise(1, "벤치프레스", listOf(set(1, "80", 8))),
                    exercise(4, "딥스", listOf(set(1, null, 10)), RecordType.REPS),
                ),
                record("a", "2026-10-14T11:00:00Z", exercise(4, "딥스", listOf(set(1, null, 8), set(2, null, 7)), RecordType.REPS)),
            ),
            serverChecked = true,
        )

    @Test
    fun picksAreMostRecentFirst() {
        val picks = history.exercisePicks()
        assertEquals(listOf(1L, 4L), picks.map { it.exerciseId })
        assertEquals(LocalDate.parse("2026-10-27"), picks[0].lastDate)
        assertEquals(LocalDate.parse("2026-10-21"), picks[1].lastDate)
        assertEquals(RecordType.REPS, picks[1].recordType)
    }

    /** 건너뛴 세트는 빼고, 한국 날짜가 같은 두 기록은 최고 무게는 큰 값, 볼륨은 합이다 */
    @Test
    fun daysMergeSameDateAndSkipUndoneSets() {
        val days = history.exerciseDays(1)
        assertEquals(listOf("2026-10-21", "2026-10-27").map(LocalDate::parse), days.map { it.date })
        assertEquals(BigDecimal("80"), days[0].maxWeightKg)
        assertEquals(0, BigDecimal("1340").compareTo(days[0].volumeKg))
        assertEquals("b1", days[0].clientId)
        assertEquals(BigDecimal("82.5"), days[1].maxWeightKg)
        assertEquals(0, BigDecimal("1300").compareTo(days[1].volumeKg))
        assertEquals(27L, days[1].serverId)
    }

    @Test
    fun repsOnlyDaysKeepSetValues() {
        val days = history.exerciseDays(4)
        assertEquals(listOf(listOf(8, 7), listOf(10)), days.map { it.setValues })
        assertNull(days[0].maxWeightKg)
    }

    /** Epley 82.5 × (1 + 8/30) = 104.5. 가장 큰 값을 쓴다 */
    @Test
    fun oneRepMaxUsesEpleyMaximum() {
        fun pr(
            reps: Int,
            kg: String,
            at: String,
        ) = PersonalRecordResponse(reps, BigDecimal(kg), PersonalRecordResponse.Kind.RECORD, at, 1)
        val records =
            listOf(
                pr(6, "77.5", "2026-10-14T19:00:00+09:00"),
                pr(8, "82.5", "2026-10-27T19:00:00+09:00"),
                pr(10, "70", "2026-09-30T19:00:00+09:00"),
            )
        val max = estimatedOneRepMax(records)!!
        assertEquals(BigDecimal("104.5"), max.weightKg)
        assertEquals(8, max.from.reps)
        assertEquals(8, records.latest()!!.reps)
    }

    /** W53·W56. 0kg PR은 무게 기록으로 의미가 없어 뺀다. 대표 PR은 남은 것 중 가장 최근이고, 다 0kg이면 대표 PR이 없다("—") */
    @Test
    fun zeroWeightPrsAreDropped() {
        fun pr(
            reps: Int,
            kg: String,
            at: String,
        ) = PersonalRecordResponse(reps, BigDecimal(kg), PersonalRecordResponse.Kind.BASELINE, at, 1)
        val mixed =
            listOf(
                pr(10, "0", "2026-11-12T19:00:00+09:00"),
                pr(8, "12.5", "2026-11-10T19:00:00+09:00"),
                pr(12, "0.00", "2026-11-11T19:00:00+09:00"),
            )

        assertEquals(listOf(8), mixed.withWeight().map { it.reps })
        assertEquals(8, mixed.withWeight().latest()!!.reps)
        assertNull(listOf(pr(10, "0", "2026-11-12T19:00:00+09:00")).withWeight().latest())
    }

    /**
     * D25·D26, Q-WORKOUT-25. 서버는 무게 의미와 관계없이 무거울수록 PR로 센다. 일반 무게는 0kg PR을 빼고, 맨몸 추가는 0kg(맨몸)도 두며,
     * 보조 무게는 가장 큰 보조(가장 쉬운 세트)가 PR이 되므로 하나도 보이지 않는다. 추정 최대 1회는 일반 무게만이다
     */
    @Test
    fun prsFollowWeightType() {
        fun pr(
            reps: Int,
            kg: String,
        ) = PersonalRecordResponse(reps, BigDecimal(kg), PersonalRecordResponse.Kind.RECORD, "2026-11-10T19:00:00+09:00", 1)
        val records = listOf(pr(12, "0"), pr(10, "10"))

        assertEquals(listOf(10), records.shownFor(WeightType.EXTERNAL).map { it.reps })
        assertEquals(listOf(12, 10), records.shownFor(WeightType.ADDITIONAL).map { it.reps })
        assertEquals(emptyList<PersonalRecordResponse>(), records.shownFor(WeightType.ASSISTANCE))

        assertEquals(
            listOf(true, true, false),
            listOf(WeightType.EXTERNAL, WeightType.ADDITIONAL, WeightType.ASSISTANCE).map { it.showsPr },
        )
        assertEquals(
            listOf(true, false, false),
            listOf(WeightType.EXTERNAL, WeightType.ADDITIONAL, WeightType.ASSISTANCE).map { it.showsOneRepMax },
        )
    }

    /** 고르기 줄은 가장 최근 기록의 무게 의미를 쓴다(D24-D26). 기록마다 당시 값이 남아 있다 */
    @Test
    fun picksCarryLatestWeightType() {
        val assisted = exercise(9, "어시스트 풀업", listOf(set(1, "20", 8))).copy(weightType = WeightType.ASSISTANCE)
        val added = exercise(9, "어시스트 풀업", listOf(set(1, "0", 8))).copy(weightType = WeightType.ADDITIONAL)
        val picks =
            ExerciseHistory(
                listOf(record("new", "2026-10-27T11:00:00Z", assisted), record("old", "2026-10-20T11:00:00Z", added)),
                serverChecked = true,
            ).exercisePicks()

        assertEquals(listOf(WeightType.ASSISTANCE), picks.map { it.weightType })
        assertEquals(listOf(WeightType.EXTERNAL, WeightType.EXTERNAL), history.exercisePicks().map { it.weightType })
    }

    /** 기록 상세의 "새 기록"에서 보조 무게 종목만 뺀다 */
    @Test
    fun newRecordsDropAssistanceExercises() {
        val exercises =
            listOf(
                exercise(1, "벤치프레스", emptyList()),
                exercise(2, "딥스", emptyList()).copy(weightType = WeightType.ADDITIONAL),
                exercise(3, "어시스트 풀업", emptyList()).copy(weightType = WeightType.ASSISTANCE),
            )

        assertEquals(setOf(1L, 2L), setOf(1L, 2L, 3L).withoutAssistance(exercises))
        assertEquals(setOf(1L), setOf(1L).withoutAssistance(exercises.take(2)))
    }
}
