package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionEntity
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.newRecordExerciseJson
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordDetail
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordList
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.summaryJson
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** 운동별 기록(W53-W57)의 재료: 폰 기록과 서버 기록 상세를 합친다 */
class DefaultExerciseHistoryRepositoryTest {
    private val dao = FakeWorkoutSessionDao()
    private val service = FakeRecordWorkoutService()
    private val clock = Clock.fixed(Instant.parse("2026-10-28T00:00:00Z"), ZoneId.of("Asia/Seoul"))
    private val repository = DefaultExerciseHistoryRepository(dao, service, { 1L }, clock)

    /** 폰 사본이 서버에도 있으면 서버 ID와 새 PR을 붙이고, 서버에만 있는 기록은 상세를 읽어 종목을 센다. 상세는 다시 부르지 않는다 */
    @Test
    fun mergesLocalAndServerOnlyRecordsAndCachesDetails() =
        runBlocking {
            local(A)
            service.list = {
                recordList(
                    listOf(
                        summaryJson(5, A, "2026-10-27T11:00:00+09:00", newRecordExercises = newRecordExerciseJson(42, "벤치프레스")),
                        summaryJson(9, C, "2026-10-27T20:07:00+09:00"),
                    ),
                )
            }
            service.detail = { recordDetail(DETAIL) }

            val history = repository.getHistory()

            assertTrue(history.serverChecked)
            assertFalse(history.truncated)
            assertEquals(listOf(C, A), history.records.map { it.clientId })
            assertEquals(5L, history.records[1].serverId)
            assertEquals(setOf(42L), history.records[1].newRecordExerciseIds)
            assertEquals(listOf(9L), history.records[0].exercises.map { it.exerciseId })
            assertEquals("2025-10-28" to "2026-10-28", service.listRanges.first())

            repository.getHistory()
            assertEquals(listOf(9L), service.detailIds)
        }

    @Test
    fun offlineUsesPhoneRecordsOnly() =
        runBlocking {
            local(A)
            service.list = { FakeRecordWorkoutService.offline() }

            val history = repository.getHistory()

            assertFalse(history.serverChecked)
            assertEquals(listOf(A), history.records.map { it.clientId })
        }

    private fun local(clientId: String) {
        dao.rows[clientId] =
            WorkoutSessionEntity(
                clientId = clientId,
                memberId = 1,
                state = "SAVED",
                startedAt = "2026-10-27T10:00:00+09:00",
                endedAt = "2026-10-27T11:00:00+09:00",
                routineId = null,
                scheduleId = null,
                scheduledDate = null,
                routineName = null,
                startExercises = "[]",
                performedExercises = "[]",
                currentExerciseOrder = null,
                currentSetNo = null,
                restEndsAtEpochMillis = null,
                restExerciseOrder = null,
                restSetNo = null,
            )
    }

    private companion object {
        const val A = "00000000-0000-0000-0000-0000000000a1"
        const val C = "00000000-0000-0000-0000-0000000000c1"
        const val DETAIL =
            """{"id":9,"clientUuid":"$C","totalVolumeKg":0,"routineId":null,"routineName":null,"scheduleId":null,""" +
                """"scheduledDate":null,"startedAt":"2026-10-27T19:02:00+09:00","endedAt":"2026-10-27T20:07:00+09:00",""" +
                """"startExercises":[],"performedExercises":[{"sortOrder":1,"originStartOrder":null,"exerciseId":9,""" +
                """"exerciseName":"플랭크","recordType":"DURATION","weightType":"NONE","restSeconds":60,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":null,"reps":null,"durationSeconds":60},""" +
                """"actual":{"weightKg":null,"reps":null,"durationSeconds":75},"status":"COMPLETED","completedAt":"2026-10-27T19:40:00+09:00"}]}]}"""
    }
}
