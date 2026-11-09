package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordDetail
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordList
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.summaryJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.error
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** 플랜 S15P31E101-379 T1-T10. 이전 기록에 서버 완료 기록을 합친다. 벤치(42) 1세트의 실제 횟수로 어느 기록을 골랐는지 본다 */
class LastPerformedServerTest {
    private val dao = FakeWorkoutSessionDao()
    private val service = FakeRecordWorkoutService()
    private var memberId: Long? = 1

    private fun repository(scheduler: TestCoroutineScheduler) =
        DefaultWorkoutSessionRepository(dao, service, { memberId }, CLOCK, StandardTestDispatcher(scheduler))

    /** T1. 폰에 없고 서버에만 있는 기록을 쓴다 */
    @Test
    fun serverOnlyRecordIsUsed() =
        runTest {
            serverSessions(serverBench(1, S1, OCT_20, reps = 7))

            val result = repository(testScheduler).getLastPerformed(setOf(42))

            assertEquals(7, result.exercises.reps())
            assertTrue(result.serverChecked)
        }

    /** T2. 서버 기록이 폰 기록보다 최신이면 서버 것 */
    @Test
    fun newerServerRecordWins() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6)
            serverSessions(serverBench(1, S1, OCT_20, reps = 9))

            assertEquals(9, repository.getLastPerformed(setOf(42)).exercises.reps())
        }

    /** T3. 폰 기록이 더 최신이면 서버 상세를 부르지 않는다 */
    @Test
    fun newerPhoneRecordSkipsDetail() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_20_INSTANT, reps = 6)
            serverSessions(serverBench(1, S1, OCT_10, reps = 9))

            assertEquals(6, repository.getLastPerformed(setOf(42)).exercises.reps())
            assertTrue(service.detailIds.isEmpty())
        }

    /** T4. 폰과 서버에 같은 기록(서버는 대문자 clientUuid)이 있으면 폰 사본 하나만 쓰고 상세를 부르지 않는다 */
    @Test
    fun duplicateUsesPhoneCopyOnce() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended(S1, OCT_10_INSTANT, reps = 6)
            serverSessions(serverBench(1, S1.uppercase(), OCT_20, reps = 9))

            assertEquals(6, repository.getLastPerformed(setOf(42)).exercises.reps())
            assertTrue(service.detailIds.isEmpty())
        }

    /** T5. 오프라인이면 이 폰 기록만 쓴다 */
    @Test
    fun offlineUsesPhoneOnly() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6)
            service.list = { FakeRecordWorkoutService.offline() }

            val result = repository.getLastPerformed(setOf(42))

            assertEquals(6, result.exercises.reps())
            assertFalse(result.serverChecked)
        }

    /** T6. 서버 상세가 실패하면 서버 결과를 모두 버리고 폰 기록만으로 고른다 */
    @Test
    fun serverErrorUsesPhoneOnly() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6)
            serverSessions(serverBench(1, S1, OCT_20, reps = 9))
            service.detail = { error(500, "UNKNOWN") }

            val result = repository.getLastPerformed(setOf(42))

            assertEquals(6, result.exercises.reps())
            assertFalse(result.serverChecked)
        }

    /** T7. 현재 회원이 없으면 서버를 부르지 않는다. 로그아웃 뒤 남은 토큰의 다른 회원 서버 기록을 쓰지 않는다 */
    @Test
    fun noMemberDoesNotCallServer() =
        runTest {
            serverSessions(serverBench(1, S1, OCT_20, reps = 9))
            memberId = null

            assertTrue(repository(testScheduler).getLastPerformed(setOf(42)).exercises.isEmpty())
            assertTrue(service.listRanges.isEmpty())
            assertTrue(service.detailIds.isEmpty())
        }

    /** T8. 오늘(한국 날짜)까지 양 끝 포함 366일을 조회한다 */
    @Test
    fun queriesLast366Days() =
        runTest {
            repository(testScheduler).getLastPerformed(setOf(42))

            assertEquals(listOf("2025-10-30" to "2026-10-30"), service.listRanges)
        }

    /** T9. 서버 상세는 최신부터 10회까지만 부르고, 찾지 못하면 이력 없음이다 */
    @Test
    fun detailCallsAreCapped() =
        runTest {
            serverSessions(
                *(1L..12L)
                    .map { id -> serverSession(id, uuid(id), "2026-10-${id.toString().padStart(2, '0')}T10:00:00+09:00", PLANK) }
                    .toTypedArray(),
            )

            assertTrue(repository(testScheduler).getLastPerformed(setOf(42)).exercises.isEmpty())
            assertEquals((12L downTo 3L).toList(), service.detailIds)
        }

    /** T10. 최신 서버 기록에서 모두 건너뛴 종목은 수행이 아니라 그 전 폰 기록을 쓴다(D30, -326 결정 3) */
    @Test
    fun skippedServerExerciseFallsBackToPhone() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6)
            serverSessions(serverBench(1, S1, OCT_20, reps = null))

            assertEquals(6, repository.getLastPerformed(setOf(42)).exercises.reps())
            assertEquals(listOf(1L), service.detailIds)
        }

    /** 리뷰 F3. 첫 상세에서 서버 벤치를 찾은 뒤 다음 상세가 실패하면 서버 결과를 모두 버리고 폰 기록만으로 고른다 */
    @Test
    fun partialServerSuccessThenFailureUsesPhoneOnly() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6, plankSeconds = 40)
            val bench = serverBench(2, S2, OCT_20, reps = 9)
            serverSessions(bench, serverSession(1, S1, "2026-10-15T10:00:00+09:00", PLANK))
            service.detail = { id -> if (id == 2L) recordDetail(bench.detail) else error(500, "UNKNOWN") }

            val result = repository.getLastPerformed(setOf(42, 9))

            assertEquals(6, result.exercises.reps())
            assertEquals(
                40,
                result.exercises
                    .getValue(9)
                    .sets
                    .single()
                    .actual
                    ?.durationSeconds,
            )
            assertFalse(result.serverChecked)
            assertEquals(listOf(2L, 1L), service.detailIds)
        }

    /** 리뷰 F1. 목록 응답을 기다리는 동안 로그아웃하면 결과를 버린다 */
    @Test
    fun logoutWhileListPendingDiscardsResult() =
        runTest {
            val repository = repository(testScheduler)
            repository.ended("phone", OCT_10_INSTANT, reps = 6)
            val gate = CompletableDeferred<Unit>()
            service.list = {
                gate.await()
                recordList(emptyList())
            }

            val call = async { runCatching { repository.getLastPerformed(setOf(42)) } }
            runCurrent()
            memberId = null
            gate.complete(Unit)

            assertTrue(call.await().exceptionOrNull() is MemberChangedException)
        }

    /** 리뷰 F1. 상세 응답을 기다리는 동안 다른 회원으로 바뀌면 결과를 버린다. 폰 기록 대체 경로도 같다 */
    @Test
    fun memberSwitchWhileDetailPendingDiscardsResult() =
        runTest {
            val repository = repository(testScheduler)
            val bench = serverBench(1, S1, OCT_20, reps = 9)
            serverSessions(bench)
            val gate = CompletableDeferred<Unit>()
            service.detail = {
                gate.await()
                recordDetail(bench.detail)
            }

            val call = async { runCatching { repository.getLastPerformed(setOf(42)) } }
            runCurrent()
            memberId = 2
            gate.complete(Unit)
            assertTrue(call.await().exceptionOrNull() is MemberChangedException)

            memberId = 1
            val offline = CompletableDeferred<Unit>()
            service.list = {
                offline.await()
                FakeRecordWorkoutService.offline()
            }
            val fallback = async { runCatching { repository.getLastPerformed(setOf(42)) } }
            runCurrent()
            memberId = 2
            offline.complete(Unit)
            assertTrue(fallback.await().exceptionOrNull() is MemberChangedException)
        }

    private class ServerSession(
        val id: Long,
        val summary: String,
        val detail: String,
    )

    /** 서버 목록과 상세 응답을 정한다. 상세는 ID로 찾는다 */
    private fun serverSessions(vararg sessions: ServerSession) {
        service.list = { recordList(sessions.map { it.summary }) }
        val details = sessions.associate { it.id to it.detail }
        service.detail = { id -> recordDetail(details.getValue(id)) }
    }

    /** 서버의 벤치(42) 1세트 기록. [reps]가 null이면 건너뛴 세트다 */
    private fun serverBench(
        id: Long,
        clientUuid: String,
        startedAt: String,
        reps: Int?,
    ): ServerSession {
        val actual = reps?.let { """{"weightKg":60,"reps":$it,"durationSeconds":null}""" } ?: "null"
        val status = if (reps == null) "SKIPPED" else "COMPLETED"
        val completedAt = if (reps == null) "null" else "\"$startedAt\""
        val exercise =
            """{"sortOrder":1,"originStartOrder":null,"exerciseId":42,"exerciseName":"바벨 벤치프레스","recordType":"WEIGHT_REPS",""" +
                """"weightType":"EXTERNAL","restSeconds":90,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":60,"reps":8,"durationSeconds":null},""" +
                """"actual":$actual,"status":"$status","completedAt":$completedAt}]}"""
        return serverSession(id, clientUuid, startedAt, exercise)
    }

    private fun serverSession(
        id: Long,
        clientUuid: String,
        startedAt: String,
        exercise: String,
    ): ServerSession {
        val endedAt = startedAt.replaceRange(11, 13, "11")
        return ServerSession(
            id,
            summaryJson(id, clientUuid, endedAt, startedAt = startedAt),
            """{"id":$id,"clientUuid":"$clientUuid","totalVolumeKg":480,""" +
                """"routineId":null,"routineName":null,"scheduleId":null,"scheduledDate":null,""" +
                """"startedAt":"$startedAt","endedAt":"$endedAt","startExercises":[],"performedExercises":[$exercise]}""",
        )
    }

    /** 이 폰에 벤치(42) 1세트를 [reps]회 완료한 종료 세션을 남긴다 */
    private suspend fun DefaultWorkoutSessionRepository.ended(
        clientId: String,
        startedAt: Instant,
        reps: Int,
        plankSeconds: Int? = null,
    ) {
        val set = SessionSet(1, null, SetValues(BigDecimal("60"), 8), SetValues(BigDecimal("60"), reps), SetStatus.COMPLETED, startedAt)
        val bench = SessionExercise(1, null, 42, "바벨 벤치프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, 90, false, listOf(set))
        val plank =
            plankSeconds?.let {
                val plankSet =
                    SessionSet(1, null, SetValues(durationSeconds = 60), SetValues(durationSeconds = it), SetStatus.COMPLETED, startedAt)
                SessionExercise(2, null, 9, "플랭크", RecordType.DURATION, WeightType.NONE, 60, false, listOf(plankSet))
            }
        start(
            WorkoutSession(
                clientId = clientId,
                startedAt = startedAt,
                source = null,
                startExercises = emptyList(),
                performedExercises = listOfNotNull(bench, plank),
            ),
        )
        finish(clientId, startedAt.plusSeconds(600))
    }

    private fun uuid(id: Long) = "00000000-0000-0000-0000-" + id.toString().padStart(12, '0')

    private fun Map<Long, SessionExercise>.reps() =
        getValue(42)
            .sets
            .single()
            .actual
            ?.reps

    private companion object {
        /** 2026-10-30 09:00 한국 시각 */
        val CLOCK: Clock = Clock.fixed(Instant.parse("2026-10-30T00:00:00Z"), ZoneOffset.UTC)

        const val S1 = "00000000-0000-0000-0000-0000000000a1"
        const val S2 = "00000000-0000-0000-0000-0000000000a2"
        const val OCT_10 = "2026-10-10T10:00:00+09:00"
        const val OCT_20 = "2026-10-20T10:00:00+09:00"
        val OCT_10_INSTANT: Instant = Instant.parse("2026-10-10T01:00:00Z")
        val OCT_20_INSTANT: Instant = Instant.parse("2026-10-20T01:00:00Z")

        /** 벤치가 아닌 종목(플랭크 9) 하나 */
        const val PLANK =
            """{"sortOrder":1,"originStartOrder":null,"exerciseId":9,"exerciseName":"플랭크","recordType":"DURATION",""" +
                """"weightType":"NONE","restSeconds":60,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":null,"reps":null,"durationSeconds":60},""" +
                """"actual":{"weightKg":null,"reps":null,"durationSeconds":75},"status":"COMPLETED","completedAt":null}]}"""
    }
}
