package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.RoutineResponse
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.deleted
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.exerciseJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routine
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routineJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routineList
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.WeightType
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
import java.io.IOException
import java.math.BigDecimal

private typealias ListResponse = suspend () -> retrofit2.Response<com.nyamnyam.core.network.generated.model.ApiResponseRoutineListResponse>

/**
 * 플랜 S15P31E101-114의 인수 테스트 T1-T10. 전체 수신 뒤에만 사본을 교체하는지, 쓰기 응답을 사본에 반영하는지,
 * PUT 본문이 기존 항목 ID를 유지하는지 본다. 서비스와 DAO는 대역이다.
 */
class DefaultRoutineRepositoryTest {
    private val dao = FakeRoutineCacheDao()
    private val service = FakeRoutineWorkoutService()
    private val repository = DefaultRoutineRepository(service, dao)

    @Test
    fun refreshReplacesWholeCopyInIdOrder() =
        runTest {
            dao.rows = linkedMapOf(7L to stored(7), 9L to stored(9))
            service.list = {
                routineList(
                    listOf(
                        routineJson(
                            id = 3,
                            name = "상체 A",
                            exercises =
                                listOf(
                                    exerciseJson(
                                        routineExerciseId = 31,
                                        exerciseId = 42,
                                        sortOrder = 1,
                                        restSeconds = 120,
                                        targets =
                                            listOf(
                                                """{"setNo":1,"targetWeightKg":60,"targetReps":8,"targetDurationSeconds":null}""",
                                                """{"setNo":2,"targetWeightKg":62.5,"targetReps":6,"targetDurationSeconds":null}""",
                                            ),
                                    ),
                                    exerciseJson(
                                        routineExerciseId = 32,
                                        exerciseId = 7,
                                        sortOrder = 2,
                                        recordType = "DURATION",
                                        weightType = "NONE",
                                        targets =
                                            listOf(
                                                """{"setNo":1,"targetWeightKg":null,"targetReps":null,"targetDurationSeconds":45}""",
                                            ),
                                    ),
                                ),
                        ),
                        routineJson(id = 8),
                        routineJson(id = 5),
                    ),
                )
            }

            repository.refreshRoutines()

            val routines = repository.getRoutines()
            assertEquals(1, dao.replaceCount)
            assertEquals(listOf(3L, 5L, 8L), routines.map { it.id })
            val first = routines.first()
            assertEquals("상체 A", first.name)
            assertEquals(listOf(31L, 32L), first.exercises.map { it.routineExerciseId })
            assertEquals(listOf(1, 2), first.exercises.map { it.sortOrder })
            assertEquals(120, first.exercises[0].restSeconds)
            assertEquals(RecordType.WEIGHT_REPS, first.exercises[0].recordType)
            assertEquals(WeightType.EXTERNAL, first.exercises[0].weightType)
            assertEquals(BigDecimal("62.5"), first.exercises[0].targets[1].weightKg)
            assertEquals(6, first.exercises[0].targets[1].reps)
            assertEquals(RecordType.DURATION, first.exercises[1].recordType)
            assertEquals(WeightType.NONE, first.exercises[1].weightType)
            assertEquals(45, first.exercises[1].targets[0].durationSeconds)
            assertNull(first.exercises[1].targets[0].weightKg)
        }

    @Test
    fun refreshFailureKeepsExistingCopy() =
        runTest {
            val networkFailure: ListResponse = { throw IOException("끊김") }
            val forbidden: ListResponse = { FakeRoutineWorkoutService.error(403, "MEMBER_NOT_ONBOARDED") }
            val unknownEnum: ListResponse = {
                routineList(listOf(routineJson(id = 1, exercises = listOf(exerciseJson(11, 42, 1, recordType = "TEMPO")))))
            }
            val duplicateId: ListResponse = { routineList(listOf(routineJson(id = 1), routineJson(id = 1))) }
            val cases =
                listOf(
                    Triple("연결 실패", networkFailure, ApiException.NETWORK),
                    Triple("서버 거절", forbidden, "MEMBER_NOT_ONBOARDED"),
                    Triple("미지 enum", unknownEnum, ApiException.UNKNOWN),
                    Triple("같은 ID 둘", duplicateId, ApiException.UNKNOWN),
                )
            for ((name, response, expectedCode) in cases) {
                dao.rows = linkedMapOf(7L to stored(7))
                dao.replaceCount = 0
                service.list = response

                val e = expectApiException { repository.refreshRoutines() }

                assertEquals(name, expectedCode, e.code)
                assertEquals(name, listOf(7L), dao.getAll().map { it.id })
                assertEquals(name, 0, dao.replaceCount)
            }
        }

    @Test
    fun emptyListIsValidCopy() =
        runTest {
            dao.rows = linkedMapOf(7L to stored(7))
            service.list = { routineList(emptyList()) }

            repository.refreshRoutines()

            assertEquals(1, dao.replaceCount)
            assertTrue(repository.getRoutines().isEmpty())
        }

    @Test
    fun offlineReadUsesCopyOnly() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            service.list = { throw IOException("끊김") }

            assertEquals(listOf(3L, 5L), repository.getRoutines().map { it.id })
            assertEquals("루틴5", repository.getRoutine(5)?.name)
            assertNull(repository.getRoutine(99))
            assertTrue(service.listCalls.isEmpty())
        }

    @Test
    fun createPostsDraftAndUpsertsResponse() =
        runTest {
            service.create = { routine(routineJson(id = 11, name = "새 루틴"), status = 201) }
            val draft =
                RoutineDraft(
                    name = "새 루틴",
                    exercises =
                        listOf(
                            RoutineExerciseDraft(
                                routineExerciseId = null,
                                exerciseId = 42,
                                recordType = RecordType.WEIGHT_REPS,
                                weightType = WeightType.EXTERNAL,
                                restSeconds = "",
                                targets =
                                    listOf(
                                        SetTargetDraft(weightKg = "60", reps = "8"),
                                        SetTargetDraft(weightKg = "62.5", reps = "6"),
                                    ),
                            ),
                            RoutineExerciseDraft(
                                routineExerciseId = null,
                                exerciseId = 7,
                                recordType = RecordType.DURATION,
                                weightType = WeightType.NONE,
                                restSeconds = "120",
                                targets = listOf(SetTargetDraft(durationSeconds = "45")),
                            ),
                        ),
                )

            val created = repository.createRoutine(draft)

            val body = service.createBodies.single()
            assertEquals("새 루틴", body.name)
            assertEquals(listOf(null, null), body.exercises.map { it.routineExerciseId })
            assertEquals(listOf(42L, 7L), body.exercises.map { it.exerciseId })
            assertEquals(listOf(null, 120), body.exercises.map { it.restSeconds })
            val weightTargets = body.exercises[0].targets
            assertEquals(listOf(BigDecimal("60"), BigDecimal("62.5")), weightTargets.map { it.targetWeightKg })
            assertEquals(listOf(8, 6), weightTargets.map { it.targetReps })
            assertEquals(listOf(null, null), weightTargets.map { it.targetDurationSeconds })
            val durationTarget = body.exercises[1].targets.single()
            assertNull(durationTarget.targetWeightKg)
            assertNull(durationTarget.targetReps)
            assertEquals(45, durationTarget.targetDurationSeconds)
            assertEquals(11L, created.id)
            assertEquals("새 루틴", dao.getById(11)?.let { NetworkJson.decodeFromString<RoutineResponse>(it.payload).name })
            assertEquals(1, dao.upsertCount)
        }

    @Test
    fun replaceKeepsExistingIdsDropsRemovedAddsNew() =
        runTest {
            dao.rows =
                linkedMapOf(
                    5L to
                        stored(
                            5,
                            exercises =
                                listOf(
                                    exerciseJson(routineExerciseId = 11, exerciseId = 42, sortOrder = 1),
                                    exerciseJson(12, 43, 2),
                                ),
                        ),
                )
            service.replace = { _, _ ->
                routine(routineJson(id = 5, name = "바뀐 이름", exercises = listOf(exerciseJson(11, 42, 1), exerciseJson(13, 44, 2))))
            }
            val draft =
                RoutineDraft(
                    name = "바뀐 이름",
                    exercises =
                        listOf(
                            RoutineExerciseDraft(
                                11,
                                42,
                                RecordType.WEIGHT_REPS,
                                WeightType.EXTERNAL,
                                "90",
                                listOf(SetTargetDraft("65", "5")),
                            ),
                            RoutineExerciseDraft(null, 44, RecordType.REPS, WeightType.NONE, "60", listOf(SetTargetDraft(reps = "12"))),
                        ),
                )

            repository.replaceRoutine(5, draft)

            val (id, body) = service.replaceBodies.single()
            assertEquals(5L, id)
            assertEquals(listOf(11L, null), body.exercises.map { it.routineExerciseId })
            assertEquals(listOf(42L, 44L), body.exercises.map { it.exerciseId })
            assertEquals(
                BigDecimal("65"),
                body.exercises[0]
                    .targets
                    .single()
                    .targetWeightKg,
            )
            assertNull(
                body.exercises[1]
                    .targets
                    .single()
                    .targetWeightKg,
            )
            assertEquals(
                12,
                body.exercises[1]
                    .targets
                    .single()
                    .targetReps,
            )
            val copy = repository.getRoutine(5)!!
            assertEquals("바뀐 이름", copy.name)
            assertEquals(listOf(11L, 13L), copy.exercises.map { it.routineExerciseId })
        }

    @Test
    fun copiedTargetBecomesNewSetInRequest() =
        runTest {
            service.replace = { _, _ -> routine(routineJson(id = 5)) }
            val original =
                RoutineDraft(
                    name = "루틴",
                    exercises =
                        listOf(
                            RoutineExerciseDraft(
                                11,
                                42,
                                RecordType.WEIGHT_REPS,
                                WeightType.EXTERNAL,
                                "90",
                                listOf(SetTargetDraft("60", "8")),
                            ),
                        ),
                )

            val copied = original.copySet(exerciseIndex = 0, setIndex = 0)
            val edited = copied.updateTarget(exerciseIndex = 0, setIndex = 1) { it.copy(weightKg = "65") }
            repository.replaceRoutine(5, edited)

            val targets =
                service.replaceBodies
                    .single()
                    .second.exercises
                    .single()
                    .targets
            assertEquals(listOf(BigDecimal("60"), BigDecimal("65")), targets.map { it.targetWeightKg })
            assertEquals(listOf(8, 8), targets.map { it.targetReps })
            assertEquals(listOf(SetTargetDraft("60", "8")), original.exercises.single().targets)
        }

    @Test
    fun deleteRemovesCopyRow() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            service.delete = { deleted() }

            repository.deleteRoutine(3)

            assertEquals(listOf(3L), service.deleteIds)
            assertEquals(listOf(5L), repository.getRoutines().map { it.id })
        }

    @Test
    fun notFoundRemovesCopyAndPropagates() =
        runTest {
            val draft =
                RoutineDraft(
                    "루틴",
                    listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
                )
            val attempts: List<Pair<String, suspend () -> Unit>> =
                listOf(
                    "PUT" to {
                        service.replace = { _, _ -> FakeRoutineWorkoutService.error(404, "WORKOUT_ROUTINE_NOT_FOUND") }
                        repository.replaceRoutine(5, draft)
                    },
                    "DELETE" to {
                        service.delete = { FakeRoutineWorkoutService.error(404, "WORKOUT_ROUTINE_NOT_FOUND") }
                        repository.deleteRoutine(5)
                    },
                )
            for ((name, attempt) in attempts) {
                dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))

                val e = expectApiException(attempt)

                assertEquals(name, 404, e.status)
                assertEquals(name, "WORKOUT_ROUTINE_NOT_FOUND", e.code)
                assertEquals(name, listOf(3L), dao.getAll().map { it.id })
            }

            // 경로가 없는 서버의 맨 404(코드 없음)는 루틴 삭제가 아니므로 사본을 지우지 않는다(2026-10-23 관제 확인)
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            service.replace = { _, _ -> FakeRoutineWorkoutService.error(404, ApiException.UNKNOWN) }
            val bare = expectApiException { repository.replaceRoutine(5, draft) }
            assertEquals(404, bare.status)
            assertEquals(listOf(3L, 5L), dao.getAll().map { it.id })
        }

    @Test
    fun writesAreNotRetried() =
        runTest {
            dao.rows = linkedMapOf(5L to stored(5))
            service.create = { throw IOException("끊김") }
            service.replace = { _, _ -> throw IOException("끊김") }
            service.delete = { throw IOException("끊김") }
            val draft =
                RoutineDraft(
                    "루틴",
                    listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
                )

            assertEquals(ApiException.NETWORK, expectApiException { repository.createRoutine(draft) }.code)
            assertEquals(ApiException.NETWORK, expectApiException { repository.replaceRoutine(5, draft) }.code)
            assertEquals(ApiException.NETWORK, expectApiException { repository.deleteRoutine(5) }.code)

            assertEquals(1, service.createBodies.size)
            assertEquals(1, service.replaceBodies.size)
            assertEquals(1, service.deleteIds.size)
            assertEquals(listOf(5L), dao.getAll().map { it.id })
            assertEquals(0, dao.upsertCount)
        }

    /** 리뷰 A: 지연된 전체 조회가 그사이 성공한 삭제·수정을 되살리면 안 된다(D50). 같은 Repository 인스턴스를 홈·편집이 공유한다 */
    @Test
    fun staleRefreshDoesNotOverwriteLaterWrites() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            val gate = CompletableDeferred<Unit>()
            service.list = {
                gate.await()
                routineList(listOf(routineJson(id = 3), routineJson(id = 5)))
            }
            service.delete = { deleted() }
            service.replace = { _, _ -> routine(routineJson(id = 3, name = "수정됨")) }
            val draft =
                RoutineDraft(
                    "수정됨",
                    listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
                )

            val stale = launch { repository.refreshRoutines() }
            runCurrent()
            repository.deleteRoutine(5)
            repository.replaceRoutine(3, draft)
            gate.complete(Unit)
            stale.join()

            assertEquals(0, dao.replaceCount)
            assertEquals(listOf(3L), repository.getRoutines().map { it.id })
            assertEquals("수정됨", repository.getRoutine(3)?.name)

            service.list = { routineList(listOf(routineJson(id = 3, name = "서버"), routineJson(id = 8))) }
            repository.refreshRoutines()
            advanceUntilIdle()
            assertEquals(1, dao.replaceCount)
            assertEquals(listOf(3L, 8L), repository.getRoutines().map { it.id })
            assertEquals("서버", repository.getRoutine(3)?.name)
        }

    private fun stored(
        id: Long,
        exercises: List<String> = listOf(exerciseJson(routineExerciseId = id * 10 + 1, exerciseId = 42, sortOrder = 1)),
    ) = RoutineCacheEntity(id, routineJson(id, exercises = exercises))

    private suspend fun expectApiException(block: suspend () -> Unit): ApiException {
        try {
            block()
        } catch (e: ApiException) {
            return e
        }
        fail("ApiException이 나야 한다")
        error("unreachable")
    }
}
