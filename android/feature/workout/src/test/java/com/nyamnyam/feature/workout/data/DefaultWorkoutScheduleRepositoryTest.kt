package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutScheduleCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleListResponse
import com.nyamnyam.core.network.generated.model.WorkoutScheduleCreateRequest
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.deleted
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.error
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.schedule
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.scheduleJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.scheduleList
import com.nyamnyam.feature.workout.data.model.WorkoutSchedule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** 플랜 S15P31E101-119 T5·T6과 리뷰 A·B. 일정 사본의 전체 교체, 실패 때 유지(D32), 회원 경계, 늦은 응답 버리기 */
class DefaultWorkoutScheduleRepositoryTest {
    // 한국 2026-10-28 오전 0시 30분. UTC로는 아직 10-27이라 한국 날짜로 기간을 잡는지 함께 본다
    private val clock = Clock.fixed(Instant.parse("2026-10-27T15:30:00Z"), ZoneOffset.UTC)
    private var memberId: Long? = MEMBER

    private fun repository(
        service: FakeRoutineWorkoutService,
        dao: FakeWorkoutScheduleCacheDao,
    ) = DefaultWorkoutScheduleRepository(service, dao, { memberId }, clock)

    @Test
    fun refreshReplacesOnSuccess() =
        runTest {
            val service = FakeRoutineWorkoutService()
            service.schedules = {
                scheduleList(listOf(scheduleJson(1, 7, "2026-10-26"), scheduleJson(2, null, "2026-10-28", completedSessionId = 30)))
            }
            val dao = FakeWorkoutScheduleCacheDao()
            dao.insertAll(listOf(row(99, "2026-10-01")))
            val repository = repository(service, dao)

            repository.refreshSchedules()

            assertEquals(listOf("2026-09-30" to "2027-09-30"), service.scheduleRanges)
            assertEquals(
                listOf(
                    WorkoutSchedule(1, 7, LocalDate.of(2026, 10, 26), completedOnServer = false),
                    WorkoutSchedule(2, null, LocalDate.of(2026, 10, 28), completedOnServer = true, completedSessionId = 30),
                ),
                repository.getSchedules(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 12, 31)),
            )
            assertNull(repository.getSchedule(99))
            assertTrue(dao.rows.values.all { it.memberId == MEMBER })
        }

    @Test
    fun refreshFailureKeepsCache() =
        runTest {
            val service = FakeRoutineWorkoutService()
            service.schedules = { throw IOException("끊김") }
            val dao = FakeWorkoutScheduleCacheDao()
            val kept = row(5, "2026-10-28")
            dao.insertAll(listOf(kept))
            val repository = repository(service, dao)

            try {
                repository.refreshSchedules()
                fail("ApiException이 나야 한다")
            } catch (e: ApiException) {
                assertEquals(ApiException.NETWORK, e.code)
            }

            assertEquals(listOf(kept), dao.rows.values.toList())
        }

    /** 리뷰 A. 다른 회원이 받은 사본은 읽지 않고, 로그아웃 상태에서는 읽지도 받지도 않는다 */
    @Test
    fun otherMembersCopyIsHidden() =
        runTest {
            val service = FakeRoutineWorkoutService()
            val dao = FakeWorkoutScheduleCacheDao()
            dao.insertAll(listOf(row(5, "2026-10-28", member = 2)))
            val repository = repository(service, dao)

            assertTrue(repository.getSchedules(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 31)).isEmpty())
            assertNull(repository.getSchedule(5))

            memberId = null
            repository.refreshSchedules()
            assertTrue(service.scheduleRanges.isEmpty())
            assertEquals(setOf(5L), dao.rows.keys)
        }

    /** 리뷰 B. 먼저 시작한 갱신 A의 응답이 뒤에 시작한 갱신 B보다 늦게 와도 B가 반영한 완료 연결을 되돌리지 않는다 */
    @Test
    fun lateResponseOfEarlierRefreshIsDropped() =
        runTest {
            val service = FakeRoutineWorkoutService()
            val gates = ArrayDeque<CompletableDeferred<Response<ApiResponseWorkoutScheduleListResponse>>>()
            service.schedules = { CompletableDeferred<Response<ApiResponseWorkoutScheduleListResponse>>().also(gates::addLast).await() }
            val dao = FakeWorkoutScheduleCacheDao()
            val repository = repository(service, dao)

            launch { repository.refreshSchedules() }
            runCurrent()
            launch { repository.refreshSchedules() }
            runCurrent()
            val (first, second) = gates.toList()

            second.complete(scheduleList(listOf(scheduleJson(5, 7, "2026-10-28", completedSessionId = 30))))
            advanceUntilIdle()
            first.complete(scheduleList(listOf(scheduleJson(5, 7, "2026-10-28"))))
            advanceUntilIdle()

            assertEquals(true, repository.getSchedule(5)?.completedOnServer)
        }

    /** 플랜 S15P31E101-332 T1. 생성 DTO로 보내고 응답을 현재 회원의 사본에 넣는다 */
    @Test
    fun createPutsResponseIntoCache() =
        runTest {
            val service = FakeRoutineWorkoutService()
            service.createScheduleResponse = { schedule(scheduleJson(12, 7, "2026-10-30"), status = 201) }
            val dao = FakeWorkoutScheduleCacheDao()
            val repository = repository(service, dao)

            val created = repository.createSchedule(7, LocalDate.of(2026, 10, 30))

            assertEquals(listOf(WorkoutScheduleCreateRequest(7, "2026-10-30")), service.createScheduleBodies)
            assertEquals(WorkoutSchedule(12, 7, LocalDate.of(2026, 10, 30), completedOnServer = false), created)
            assertEquals(row(12, "2026-10-30"), dao.rows[12])
        }

    /** T2·T3. 이동은 그 행만 덮어쓰고, 삭제는 그 행만 지운다 */
    @Test
    fun moveAndDeleteTouchOnlyThatRow() =
        runTest {
            val service = FakeRoutineWorkoutService()
            service.moveScheduleResponse = { id, body -> schedule(scheduleJson(id, 7, body.scheduledDate)) }
            service.deleteScheduleResponse = { deleted() }
            val dao = FakeWorkoutScheduleCacheDao()
            dao.insertAll(listOf(row(1, "2026-10-28"), row(2, "2026-10-29")))
            val repository = repository(service, dao)

            repository.moveSchedule(1, LocalDate.of(2026, 10, 30))
            assertEquals(listOf(row(1, "2026-10-30"), row(2, "2026-10-29")), dao.rows.values.toList())
            assertEquals(
                "2026-10-30",
                service.moveScheduleBodies
                    .single()
                    .second.scheduledDate,
            )

            repository.deleteSchedule(1)
            assertEquals(listOf(row(2, "2026-10-29")), dao.rows.values.toList())
            assertEquals(listOf(1L), service.deleteScheduleIds)
        }

    /** T4. 연결 실패와 서버 거절이면 같은 코드로 던지고 사본은 그대로다 */
    @Test
    fun failuresKeepCache() =
        runTest {
            // null이면 연결 실패, 값이 있으면 그 상태·코드의 오류 응답
            val failures =
                listOf(
                    null to ApiException.NETWORK,
                    400 to "WORKOUT_SCHEDULE_INVALID",
                    409 to "WORKOUT_SCHEDULE_ALREADY_COMPLETED",
                )
            for ((status, code) in failures) {
                val service = FakeRoutineWorkoutService()

                fun <T> failure(): Response<T> = if (status == null) throw IOException("끊김") else error(status, code)
                service.createScheduleResponse = { failure() }
                service.moveScheduleResponse = { _, _ -> failure() }
                service.deleteScheduleResponse = { failure() }
                val dao = FakeWorkoutScheduleCacheDao()
                val kept = listOf(row(1, "2026-10-28"))
                dao.insertAll(kept)
                val repository = repository(service, dao)

                assertEquals(code, codeOf { repository.createSchedule(7, LocalDate.of(2026, 10, 30)) })
                assertEquals(kept, dao.rows.values.toList())
                assertEquals(code, codeOf { repository.moveSchedule(1, LocalDate.of(2026, 10, 30)) })
                assertEquals(kept, dao.rows.values.toList())
                assertEquals(code, codeOf { repository.deleteSchedule(1) })
                assertEquals(kept, dao.rows.values.toList())
            }
        }

    /** T5. 계약의 일정 없음(404)은 사본에서도 지운다. 코드가 다른 맨 404는 지우지 않는다 */
    @Test
    fun notFoundRemovesFromCache() =
        runTest {
            val service = FakeRoutineWorkoutService()
            val dao = FakeWorkoutScheduleCacheDao()
            val repository = repository(service, dao)

            dao.insertAll(listOf(row(1, "2026-10-28")))
            service.moveScheduleResponse = { _, _ -> error(404, "NOT_FOUND") }
            assertEquals("NOT_FOUND", codeOf { repository.moveSchedule(1, LocalDate.of(2026, 10, 30)) })
            assertEquals(setOf(1L), dao.rows.keys)

            service.moveScheduleResponse = { _, _ -> error(404, "WORKOUT_SCHEDULE_NOT_FOUND") }
            assertEquals("WORKOUT_SCHEDULE_NOT_FOUND", codeOf { repository.moveSchedule(1, LocalDate.of(2026, 10, 30)) })
            assertTrue(dao.rows.isEmpty())

            dao.insertAll(listOf(row(2, "2026-10-28")))
            service.deleteScheduleResponse = { error(404, "WORKOUT_SCHEDULE_NOT_FOUND") }
            assertEquals("WORKOUT_SCHEDULE_NOT_FOUND", codeOf { repository.deleteSchedule(2) })
            assertTrue(dao.rows.isEmpty())
        }

    /** T6. 이동 전에 출발한 갱신의 응답이 이동 뒤에 와도 이동 결과를 덮지 않는다 */
    @Test
    fun refreshStartedBeforeWriteIsDropped() =
        runTest {
            val service = FakeRoutineWorkoutService()
            val gate = CompletableDeferred<Response<ApiResponseWorkoutScheduleListResponse>>()
            service.schedules = { gate.await() }
            service.moveScheduleResponse = { id, body -> schedule(scheduleJson(id, 7, body.scheduledDate)) }
            val dao = FakeWorkoutScheduleCacheDao()
            dao.insertAll(listOf(row(1, "2026-10-28")))
            val repository = repository(service, dao)

            launch { repository.refreshSchedules() }
            runCurrent()
            repository.moveSchedule(1, LocalDate.of(2026, 10, 30))
            gate.complete(scheduleList(listOf(scheduleJson(1, 7, "2026-10-28"))))
            advanceUntilIdle()

            assertEquals(LocalDate.of(2026, 10, 30), repository.getSchedule(1)?.scheduledDate)
        }

    /** T7. 응답 예정일을 읽을 수 없으면 UNKNOWN이고 사본은 그대로다 */
    @Test
    fun unreadableResponseDateKeepsCache() =
        runTest {
            val service = FakeRoutineWorkoutService()
            service.createScheduleResponse = { schedule(scheduleJson(12, 7, "10/30/2026"), status = 201) }
            val dao = FakeWorkoutScheduleCacheDao()
            val repository = repository(service, dao)

            assertEquals(ApiException.UNKNOWN, codeOf { repository.createSchedule(7, LocalDate.of(2026, 10, 30)) })
            assertTrue(dao.rows.isEmpty())
        }

    /** 리뷰 F2. 요청 중 다른 회원으로 바뀌거나 로그아웃하면 응답·삭제·404를 어느 회원의 사본에도 반영하지 않는다 */
    @Test
    fun writeIsAppliedOnlyForRequestingMember() =
        runTest {
            for (after in listOf<Long?>(2L, null)) {
                memberId = MEMBER
                val service = FakeRoutineWorkoutService()
                val gate = CompletableDeferred<Unit>()
                service.createScheduleResponse = {
                    gate.await()
                    schedule(scheduleJson(12, 7, "2026-10-30"), status = 201)
                }
                service.deleteScheduleResponse = {
                    gate.await()
                    deleted()
                }
                service.moveScheduleResponse = { _, _ ->
                    gate.await()
                    error(404, "WORKOUT_SCHEDULE_NOT_FOUND")
                }
                val dao = FakeWorkoutScheduleCacheDao()
                val rowsOfA = listOf(row(1, "2026-10-28"), row(2, "2026-10-29"))
                dao.insertAll(rowsOfA)
                val repository = repository(service, dao)

                launch { repository.createSchedule(7, LocalDate.of(2026, 10, 30)) }
                launch { repository.deleteSchedule(1) }
                launch { runCatching { repository.moveSchedule(2, LocalDate.of(2026, 10, 31)) } }
                runCurrent()
                memberId = after
                gate.complete(Unit)
                advanceUntilIdle()

                assertEquals(rowsOfA, dao.rows.values.toList())
                assertTrue(repository.getSchedules(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 30)).isEmpty())
            }
        }

    private suspend fun codeOf(block: suspend () -> Unit): String? =
        try {
            block()
            fail("ApiException이 나야 한다")
            null
        } catch (e: ApiException) {
            e.code
        }

    private fun row(
        id: Long,
        date: String,
        member: Long = MEMBER,
    ) = WorkoutScheduleCacheEntity(id, memberId = member, routineId = 7, scheduledDate = date, completedSessionId = null)

    private companion object {
        const val MEMBER = 1L
    }
}
