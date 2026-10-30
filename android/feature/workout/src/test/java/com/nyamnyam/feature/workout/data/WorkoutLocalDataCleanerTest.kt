package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheEntity
import com.nyamnyam.core.database.WorkoutScheduleCacheEntity
import com.nyamnyam.core.database.WorkoutSessionEntity
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 탈퇴·로그아웃 때 Workout 로컬 데이터 정리(플랜 S15P31E101-286 설계 결정 5·6, S15P31E101-340). DAO는 메모리 대역이다. */
class WorkoutLocalDataCleanerTest {
    /** 플랜 T7. 그 회원의 세션은 상태와 관계없이 모두, 루틴 사본은 전부 지우고 다른 회원의 세션은 남긴다 */
    @Test
    fun clearsSessionsOfMemberAndRoutineCache() =
        runTest {
            val sessionDao = FakeWorkoutSessionDao()
            listOf(
                session("a", memberId = 1, state = "IN_PROGRESS"),
                session("b", memberId = 1, state = "PENDING_UPLOAD"),
                session("c", memberId = 1, state = "SAVED"),
                session("d", memberId = 2, state = "PENDING_UPLOAD"),
            ).forEach { sessionDao.insert(it) }
            val routineCacheDao = FakeRoutineCacheDao()
            routineCacheDao.insertAll(listOf(RoutineCacheEntity(1, 1, "{}"), RoutineCacheEntity(2, 1, "{}")))

            val scheduleCacheDao = FakeWorkoutScheduleCacheDao()
            scheduleCacheDao.insertAll(
                listOf(WorkoutScheduleCacheEntity(5, memberId = 1, routineId = 1, scheduledDate = "2026-10-28", completedSessionId = null)),
            )

            WorkoutLocalDataCleaner(sessionDao, routineRepository(routineCacheDao), scheduleCacheDao).clear(memberId = 1)

            assertEquals(listOf("d"), sessionDao.rows.keys.toList())
            assertTrue(routineCacheDao.rows.isEmpty())
            // 플랜 S15P31E101-119 T14. 일정 사본도 로그인한 회원의 것이므로 모두 지운다
            assertTrue(scheduleCacheDao.rows.isEmpty())
        }

    /**
     * 플랜 S15P31E101-340 T8. 로그아웃·만료 때는 루틴·일정 사본만 지우고, 운동 세션은 상태와 회원에 관계없이 남긴다(2.9장).
     * 다음에 로그인하는 회원에게 이전 회원의 사본이 남지 않는다
     */
    @Test
    fun signOutClearsCopiesOnly() =
        runTest {
            val sessionDao = FakeWorkoutSessionDao()
            listOf(
                session("a", memberId = 1, state = "IN_PROGRESS"),
                session("b", memberId = 1, state = "PENDING_UPLOAD"),
                session("c", memberId = 1, state = "SAVED"),
                session("d", memberId = 2, state = "PENDING_UPLOAD"),
            ).forEach { sessionDao.insert(it) }
            val routineCacheDao = FakeRoutineCacheDao()
            routineCacheDao.insertAll(listOf(RoutineCacheEntity(1, 1, "{}")))
            val scheduleCacheDao = FakeWorkoutScheduleCacheDao()
            scheduleCacheDao.insertAll(
                listOf(WorkoutScheduleCacheEntity(5, memberId = 1, routineId = 1, scheduledDate = "2026-10-28", completedSessionId = null)),
            )

            WorkoutLocalDataCleaner(sessionDao, routineRepository(routineCacheDao), scheduleCacheDao).clearOnSignOut()

            assertEquals(listOf("a", "b", "c", "d"), sessionDao.rows.keys.toList())
            assertTrue(routineCacheDao.rows.isEmpty())
            assertTrue(scheduleCacheDao.rows.isEmpty())
        }

    /**
     * S15P31E101-393 리뷰 C(T14). 로그아웃 정리 전에 출발한 루틴 갱신·생성 응답이 정리 뒤에 도착하면 버린다.
     * 회원 ID가 비기 전이거나 같은 회원이 다시 로그인한 상태면 회원 ID 비교만으로는 구별하지 못하므로 정리 세대로 가린다
     */
    @Test
    fun lateRoutineResponsesAfterSignOutCleanupAreDropped() =
        runTest {
            val routineCacheDao = FakeRoutineCacheDao()
            routineCacheDao.insertAll(listOf(RoutineCacheEntity(3, 1, "{}")))
            val service = FakeRoutineWorkoutService()
            val gate = CompletableDeferred<Unit>()
            service.list = {
                gate.await()
                FakeRoutineWorkoutService.routineList(listOf(FakeRoutineWorkoutService.routineJson(id = 8)))
            }
            service.create = {
                gate.await()
                FakeRoutineWorkoutService.routine(FakeRoutineWorkoutService.routineJson(id = 11), status = 201)
            }
            val routines = DefaultRoutineRepository(service, routineCacheDao) { 1L }
            val draft =
                RoutineDraft(
                    "새 루틴",
                    listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
                )

            val refresh = launch { routines.refreshRoutines() }
            val create = async { routines.createRoutine(draft) }
            runCurrent()
            WorkoutLocalDataCleaner(FakeWorkoutSessionDao(), routines, FakeWorkoutScheduleCacheDao()).clearOnSignOut()
            gate.complete(Unit)
            refresh.join()

            assertEquals(11L, create.await().id)
            assertTrue(routineCacheDao.rows.isEmpty())
            assertEquals(0, routineCacheDao.replaceCount)
            assertEquals(0, routineCacheDao.upsertCount)
        }

    private fun routineRepository(dao: FakeRoutineCacheDao) = DefaultRoutineRepository(FakeRoutineWorkoutService(), dao) { 1L }

    private fun session(
        clientId: String,
        memberId: Long,
        state: String,
    ) = WorkoutSessionEntity(
        clientId = clientId,
        memberId = memberId,
        state = state,
        startedAt = "2026-10-26T10:00:00+09:00",
        endedAt = null,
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
