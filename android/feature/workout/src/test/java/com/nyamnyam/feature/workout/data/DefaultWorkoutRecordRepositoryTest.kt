package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutSessionEntity
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.newRecordExerciseJson
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordDetail
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.recordList
import com.nyamnyam.feature.workout.data.FakeRecordWorkoutService.Companion.summaryJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.error
import com.nyamnyam.feature.workout.data.model.ServerRecordStatus
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** 플랜 S15P31E101-117 T2-T13. 가짜 DAO와 가짜 API로 병합·회원 귀속·실패 처리와 상세 매핑을 검사한다 */
class DefaultWorkoutRecordRepositoryTest {
    private val dao = FakeWorkoutSessionDao()
    private val service = FakeRecordWorkoutService()
    private var memberId: Long? = 1
    private val repository = DefaultWorkoutRecordRepository(dao, service) { memberId }

    @Test
    fun mergesLocalAndServerNewestFirst() =
        runBlocking {
            local(A, "PENDING_UPLOAD", endedAt = "2026-10-28T08:00:00+09:00")
            service.list = { recordList(listOf(summaryJson(5, B, "2026-10-20T11:00:00+09:00", routineName = "하체"))) }

            val result = repository.getRecords(FROM, TO)

            assertEquals(listOf(A, B), result.items.map { it.clientId })
            assertEquals(ServerRecordStatus.LOADED, result.server)
        }

    @Test
    fun sameSessionOnBothSidesIsOneSavedRow() =
        runBlocking {
            local(A, "UPLOADING")
            service.list = { recordList(listOf(summaryJson(7, A, "2026-10-20T11:00:00+09:00"))) }

            val item = repository.getRecords(FROM, TO).items.single()

            assertEquals(A, item.clientId)
            assertEquals(WorkoutSessionState.SAVED, item.state)
            assertEquals(7L, item.serverId)
        }

    @Test
    fun serverOnlyRecordIsShown() =
        runBlocking {
            service.list = { recordList(listOf(summaryJson(9, C, "2026-10-02T11:00:00+09:00"))) }

            val item = repository.getRecords(FROM, TO).items.single()

            assertEquals(C, item.clientId)
            assertEquals(WorkoutSessionState.SAVED, item.state)
            assertNull(item.routineName)
        }

    @Test
    fun localRecordsKeepUploadStates() =
        runBlocking {
            local(A, "PENDING_UPLOAD")
            local(B, "UPLOADING")
            local(C, "SAVED")
            local(D, "NEEDS_ATTENTION")
            local(E, "IN_PROGRESS", endedAt = null)

            val states = repository.getRecords(FROM, TO).items.associate { it.clientId to it.state }

            assertEquals(
                mapOf(
                    A to WorkoutSessionState.PENDING_UPLOAD,
                    B to WorkoutSessionState.UPLOADING,
                    C to WorkoutSessionState.SAVED,
                    D to WorkoutSessionState.NEEDS_ATTENTION,
                ),
                states,
            )
        }

    @Test
    fun otherMembersRecordsAreHidden() =
        runBlocking {
            local(A, "PENDING_UPLOAD", member = 2)
            local(B, "PENDING_UPLOAD", member = 1)

            assertEquals(listOf(B), repository.getRecords(FROM, TO).items.map { it.clientId })
        }

    @Test
    fun withoutCurrentMemberOnlyServerRecordsAreShown() =
        runBlocking {
            memberId = null
            local(A, "PENDING_UPLOAD")
            service.list = { recordList(listOf(summaryJson(3, D, "2026-10-05T11:00:00+09:00"))) }

            assertEquals(listOf(D), repository.getRecords(FROM, TO).items.map { it.clientId })
        }

    @Test
    fun offlineShowsLocalOnly() =
        runBlocking {
            local(A, "PENDING_UPLOAD")
            local(B, "SAVED")
            service.list = { FakeRecordWorkoutService.offline() }

            val result = repository.getRecords(FROM, TO)

            assertEquals(setOf(A, B), result.items.map { it.clientId }.toSet())
            assertEquals(ServerRecordStatus.OFFLINE, result.server)
        }

    @Test
    fun serverFailureShowsLocalAndFailed() =
        runBlocking {
            local(A, "PENDING_UPLOAD")
            service.list = { error(500, "UNKNOWN") }

            val result = repository.getRecords(FROM, TO)

            assertEquals(listOf(A), result.items.map { it.clientId })
            assertEquals(ServerRecordStatus.FAILED, result.server)
        }

    @Test
    fun rangeIsSentAsInclusive() =
        runBlocking {
            local(A, "PENDING_UPLOAD", endedAt = "2026-09-30T23:59:59+09:00")
            local(B, "PENDING_UPLOAD", endedAt = "2026-10-31T23:59:59+09:00")

            val items = repository.getRecords(FROM, TO).items

            assertEquals(listOf("2026-10-01" to "2026-10-31"), service.listRanges)
            assertEquals(listOf(B), items.map { it.clientId })
        }

    /** 리뷰 F3. 서버 ID가 있으면 폰 상태가 갱신 전이어도 상세는 저장 완료다. 내용은 폰 사본이고 서버를 부르지 않는다 */
    @Test
    fun detailOfServerConfirmedLocalCopyIsSaved() =
        runBlocking {
            local(A, "UPLOADING")
            local(B, "PENDING_UPLOAD")

            val confirmed = (repository.getRecord(A, serverId = 7) as WorkoutRecordDetail.Found).session
            val localOnly = (repository.getRecord(B, serverId = null) as WorkoutRecordDetail.Found).session

            assertEquals(WorkoutSessionState.SAVED, confirmed.state)
            assertEquals("2026-10-15T01:00:00Z", confirmed.startedAt.toString())
            assertEquals(WorkoutSessionState.PENDING_UPLOAD, localOnly.state)
            assertTrue(service.detailIds.isEmpty())
        }

    @Test
    fun detailPrefersLocalCopy() =
        runBlocking {
            local(A, "SAVED")

            val result = repository.getRecord(A, serverId = 7)

            assertTrue(result is WorkoutRecordDetail.Found)
            assertEquals(A, (result as WorkoutRecordDetail.Found).session.clientId)
            assertTrue(service.detailIds.isEmpty())
        }

    @Test
    fun serverDetailKeepsSkippedAndAddedExercises() =
        runBlocking {
            service.detail = { recordDetail(DETAIL_JSON) }

            val session = (repository.getRecord(C, serverId = 9) as WorkoutRecordDetail.Found).session

            assertEquals(listOf(9L), service.detailIds)
            assertEquals(WorkoutSessionState.SAVED, session.state)
            assertEquals(LocalDate.of(2026, 10, 26), session.source?.scheduledDate)
            val pullUp = session.performedExercises[0]
            assertTrue(pullUp.skipped)
            assertEquals(SetStatus.COMPLETED, pullUp.sets[0].status)
            assertEquals(0, BigDecimal("20").compareTo(pullUp.sets[0].actual?.weightKg))
            assertEquals(SetStatus.SKIPPED, pullUp.sets[1].status)
            assertNull(pullUp.sets[1].actual)
            val plank = session.performedExercises[1]
            assertNull(plank.originStartOrder)
            assertEquals(1, session.startExercises.size)
        }

    @Test
    fun serverDetailNotFound() =
        runBlocking {
            service.detail = { error(404, "WORKOUT_SESSION_NOT_FOUND") }

            assertEquals(WorkoutRecordDetail.NotFound, repository.getRecord(C, serverId = 9))
        }

    /** 플랜 S15P31E101-644 T5. 서버 요약의 종목 수와 새 PR 종목을 그대로 옮긴다 */
    @Test
    fun serverSummaryCarriesExerciseCountAndNewRecords() =
        runBlocking {
            val json =
                summaryJson(5, B, "2026-10-20T11:00:00+09:00", exerciseCount = 5, newRecordExercises = newRecordExerciseJson(42, "벤치프레스"))
            service.list = { recordList(listOf(json)) }

            val item = repository.getRecords(FROM, TO).items.single()

            assertEquals(5, item.exerciseCount)
            assertEquals(listOf("벤치프레스"), item.newRecordExercises)
        }

    /** T6. 폰 기록은 완료 세트가 있는 서로 다른 종목만 세고, 새 기록은 업로드 응답 사본에서 온다 */
    @Test
    fun localSummaryCountsCompletedExercisesAndNewRecords() =
        runBlocking {
            local(
                A,
                "SAVED",
                performed = "[${exercise(1, 42, "COMPLETED")},${exercise(2, 7, "SKIPPED")},${exercise(3, 9, "COMPLETED")}]",
                newRecords = BENCH_NEW_RECORD,
            )

            val item = repository.getRecords(FROM, TO).items.single()

            assertEquals(2, item.exerciseCount)
            assertEquals(listOf("벤치프레스"), item.newRecordExercises)
        }

    /** T7. 서버 상세에는 새 PR 종목이 없어 그 날 하루 목록에서 같은 세션의 종목을 읽는다 */
    @Test
    fun serverDetailMarksNewRecordExercisesFromDayList() =
        runBlocking {
            service.detail = { recordDetail(DETAIL_JSON) }
            service.list = {
                recordList(
                    listOf(
                        summaryJson(8, A, "2026-10-27T18:00:00+09:00", newRecordExercises = newRecordExerciseJson(7, "다른 세션")),
                        summaryJson(9, C, "2026-10-27T20:07:00+09:00", newRecordExercises = newRecordExerciseJson(5, "풀업")),
                    ),
                )
            }

            val found = repository.getRecord(C, serverId = 9) as WorkoutRecordDetail.Found

            assertEquals(setOf(5L), found.newRecordExerciseIds)
            assertEquals(listOf("2026-10-27" to "2026-10-27"), service.listRanges)
        }

    /** T8. 하루 목록을 읽지 못해도 상세는 보이고 새 기록 표시만 빠진다 */
    @Test
    fun serverDetailSurvivesDayListFailure() =
        runBlocking {
            service.detail = { recordDetail(DETAIL_JSON) }
            service.list = { error(500, "UNKNOWN") }

            val found = repository.getRecord(C, serverId = 9) as WorkoutRecordDetail.Found

            assertTrue(found.newRecordExerciseIds.isEmpty())
            assertEquals("상체 A", found.session.source?.routineName)
        }

    /** 폰 사본의 상세는 업로드 응답의 새 기록 종목 ID를 쓴다 */
    @Test
    fun localDetailMarksNewRecordsFromUploadCopy() =
        runBlocking {
            local(A, "SAVED", newRecords = BENCH_NEW_RECORD)

            val found = repository.getRecord(A, serverId = null) as WorkoutRecordDetail.Found

            assertEquals(setOf(42L), found.newRecordExerciseIds)
        }

    /** 리뷰 R1 F4. 재전송으로 저장돼 폰 사본의 새 기록이 비었으면 서버 ID로 그 날 목록을 읽어 채운다 */
    @Test
    fun localDetailWithoutNewRecordsFallsBackToDayList() =
        runBlocking {
            local(A, "SAVED", endedAt = "2026-10-15T11:00:00+09:00")
            service.list =
                {
                    recordList(
                        listOf(summaryJson(7, A, "2026-10-15T11:00:00+09:00", newRecordExercises = newRecordExerciseJson(42, "벤치프레스"))),
                    )
                }

            val withServer = repository.getRecord(A, serverId = 7) as WorkoutRecordDetail.Found
            val localOnly = repository.getRecord(A, serverId = null) as WorkoutRecordDetail.Found

            assertEquals(setOf(42L), withServer.newRecordExerciseIds)
            assertTrue(localOnly.newRecordExerciseIds.isEmpty())
            assertEquals(listOf("2026-10-15" to "2026-10-15"), service.listRanges)
            assertTrue(service.detailIds.isEmpty())
        }

    private fun exercise(
        order: Int,
        exerciseId: Long,
        status: String,
    ): String {
        val done = status == "COMPLETED"
        val actual = if (done) """{"weightKg":40,"reps":4,"durationSeconds":null}""" else "null"
        val completedAt = if (done) "\"2026-10-15T10:30:00+09:00\"" else "null"
        return """{"sortOrder":$order,"originStartOrder":null,"exerciseId":$exerciseId,"exerciseName":"종목$exerciseId",""" +
            """"recordType":"WEIGHT_REPS","weightType":"EXTERNAL","restSeconds":90,"skipped":${!done},"sets":[""" +
            """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":40,"reps":4,"durationSeconds":null},""" +
            """"actual":$actual,"status":"$status","completedAt":$completedAt}]}"""
    }

    private fun local(
        clientId: String,
        state: String,
        member: Long = 1,
        endedAt: String? = "2026-10-15T11:00:00+09:00",
        performed: String = "[]",
        newRecords: String? = null,
    ) {
        dao.rows[clientId] =
            WorkoutSessionEntity(
                clientId = clientId,
                memberId = member,
                state = state,
                startedAt = "2026-10-15T10:00:00+09:00",
                endedAt = endedAt,
                routineId = null,
                scheduleId = null,
                scheduledDate = null,
                routineName = null,
                startExercises = "[]",
                performedExercises = performed,
                currentExerciseOrder = null,
                currentSetNo = null,
                restEndsAtEpochMillis = null,
                restExerciseOrder = null,
                restSetNo = null,
                newRecords = newRecords,
            )
    }

    private companion object {
        val FROM: LocalDate = LocalDate.of(2026, 10, 1)
        val TO: LocalDate = LocalDate.of(2026, 10, 31)
        const val A = "00000000-0000-0000-0000-00000000000a"
        const val B = "00000000-0000-0000-0000-00000000000b"
        const val C = "00000000-0000-0000-0000-00000000000c"
        const val D = "00000000-0000-0000-0000-00000000000d"
        const val E = "00000000-0000-0000-0000-00000000000e"
        const val BENCH_NEW_RECORD = """[{"exerciseId":42,"exerciseName":"벤치프레스","reps":8,"weightKg":82.5}]"""

        private const val PULL_UP_START =
            """{"sortOrder":1,"originStartOrder":null,"exerciseId":5,"exerciseName":"풀업","recordType":"WEIGHT_REPS",""" +
                """"weightType":"ASSISTANCE","restSeconds":90,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":20,"reps":8,"durationSeconds":null},""" +
                """"actual":null,"status":"PENDING","completedAt":null},""" +
                """{"setNo":2,"originStartSetNo":null,"target":{"weightKg":20,"reps":8,"durationSeconds":null},""" +
                """"actual":null,"status":"PENDING","completedAt":null}]}"""
        private const val PULL_UP_DONE =
            """{"sortOrder":1,"originStartOrder":1,"exerciseId":5,"exerciseName":"풀업","recordType":"WEIGHT_REPS",""" +
                """"weightType":"ASSISTANCE","restSeconds":90,"skipped":true,"sets":[""" +
                """{"setNo":1,"originStartSetNo":1,"target":{"weightKg":20,"reps":8,"durationSeconds":null},""" +
                """"actual":{"weightKg":20,"reps":8,"durationSeconds":null},""" +
                """"status":"COMPLETED","completedAt":"2026-10-27T19:10:00+09:00"},""" +
                """{"setNo":2,"originStartSetNo":2,"target":{"weightKg":20,"reps":8,"durationSeconds":null},""" +
                """"actual":null,"status":"SKIPPED","completedAt":null}]}"""
        private const val PLANK_ADDED =
            """{"sortOrder":2,"originStartOrder":null,"exerciseId":9,"exerciseName":"플랭크","recordType":"DURATION",""" +
                """"weightType":"NONE","restSeconds":60,"skipped":false,"sets":[""" +
                """{"setNo":1,"originStartSetNo":null,"target":{"weightKg":null,"reps":null,"durationSeconds":60},""" +
                """"actual":{"weightKg":null,"reps":null,"durationSeconds":75},"status":"COMPLETED","completedAt":"2026-10-27T19:40:00+09:00"}]}"""
        const val DETAIL_JSON =
            """{"id":9,"clientUuid":"$C","totalVolumeKg":600,""" +
                """"routineId":1,"routineName":"상체 A","scheduleId":3,"scheduledDate":"2026-10-26",""" +
                """"startedAt":"2026-10-27T19:02:00+09:00","endedAt":"2026-10-27T20:07:00+09:00",""" +
                """"startExercises":[$PULL_UP_START],"performedExercises":[$PULL_UP_DONE,$PLANK_ADDED]}"""
    }
}
