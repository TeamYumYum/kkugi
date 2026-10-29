package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.WorkoutScheduleCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleListResponse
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
                    WorkoutSchedule(2, null, LocalDate.of(2026, 10, 28), completedOnServer = true),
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

    private fun row(
        id: Long,
        date: String,
        member: Long = MEMBER,
    ) = WorkoutScheduleCacheEntity(id, memberId = member, routineId = 7, scheduledDate = date, completedSessionId = null)

    private companion object {
        const val MEMBER = 1L
    }
}
