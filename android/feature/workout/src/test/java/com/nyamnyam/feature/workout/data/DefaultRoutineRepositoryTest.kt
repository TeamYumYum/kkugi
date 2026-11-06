package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.database.RoutineCacheEntity
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.RoutineResponse
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.deleted
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.exerciseJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routine
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routineJson
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService.Companion.routineList
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.HealthGoal
import com.nyamnyam.feature.workout.data.model.RecommendedExercise
import com.nyamnyam.feature.workout.data.model.RecommendedRoutineChoice
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.RoutineDraft
import com.nyamnyam.feature.workout.data.model.RoutineExerciseDraft
import com.nyamnyam.feature.workout.data.model.SetTargetDraft
import com.nyamnyam.feature.workout.data.model.SlotChoice
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutStyle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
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
    private var memberId: Long? = MEMBER

    /** 설정하면 다음 회원 조회 한 번이 이 신호를 기다린다. 잠금 안의 최종 회원 조회를 붙잡는 데 쓴다(리뷰 A) */
    private var memberGate: CompletableDeferred<Unit>? = null
    private val repository =
        DefaultRoutineRepository(service, dao) {
            memberGate?.let {
                memberGate = null
                it.await()
            }
            memberId
        }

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
            assertTrue(dao.rows.values.all { it.memberId == MEMBER })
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
                assertEquals(name, listOf(7L), dao.getAll(MEMBER).map { it.id })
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
            assertEquals("새 루틴", dao.getById(MEMBER, 11)?.let { NetworkJson.decodeFromString<RoutineResponse>(it.payload).name })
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
                assertEquals(name, listOf(3L), dao.getAll(MEMBER).map { it.id })
            }

            // 경로가 없는 서버의 맨 404(코드 없음)는 루틴 삭제가 아니므로 사본을 지우지 않는다(2026-10-23 관제 확인)
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            service.replace = { _, _ -> FakeRoutineWorkoutService.error(404, ApiException.UNKNOWN) }
            val bare = expectApiException { repository.replaceRoutine(5, draft) }
            assertEquals(404, bare.status)
            assertEquals(listOf(3L, 5L), dao.getAll(MEMBER).map { it.id })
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
            assertEquals(listOf(5L), dao.getAll(MEMBER).map { it.id })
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

    /** 플랜 S15P31E101-393 T4. 사본에 다른 회원의 행만 있으면 보이지 않는다 */
    @Test
    fun otherMembersCopyIsHidden() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3, member = 2))

            assertTrue(repository.getRoutines().isEmpty())
            assertNull(repository.getRoutine(3))
        }

    /** T5. 로그아웃 상태에서는 읽지도 받지도 않는다 */
    @Test
    fun signedOutReadsNothingAndDoesNotFetch() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3))
            memberId = null

            assertTrue(repository.getRoutines().isEmpty())
            assertNull(repository.getRoutine(3))
            repository.refreshRoutines()

            assertTrue(service.listCalls.isEmpty())
            assertEquals(0, dao.replaceCount)
            assertEquals(listOf(3L), dao.getAll(MEMBER).map { it.id })
        }

    /** T6. 응답을 기다리는 동안 다른 회원으로 바뀌면 응답을 버린다 */
    @Test
    fun refreshResponseDroppedWhenMemberSwitches() = runTest { assertRefreshDroppedWhenMemberBecomes(2) }

    /** T7. 응답을 기다리는 동안 로그아웃하면 응답을 버린다 */
    @Test
    fun refreshResponseDroppedWhenSignedOut() = runTest { assertRefreshDroppedWhenMemberBecomes(null) }

    private suspend fun TestScope.assertRefreshDroppedWhenMemberBecomes(after: Long?) {
        dao.rows = linkedMapOf(3L to stored(3))
        val gate = CompletableDeferred<Unit>()
        service.list = {
            gate.await()
            routineList(listOf(routineJson(id = 8)))
        }

        val refresh = launch { repository.refreshRoutines() }
        runCurrent()
        memberId = after
        gate.complete(Unit)
        refresh.join()

        assertEquals(1, service.listCalls.size)
        assertEquals(0, dao.replaceCount)
        assertEquals(listOf(3L), dao.getAll(MEMBER).map { it.id })
    }

    /** T8. 쓰기 응답을 기다리는 동안 회원이 바뀌면 결과는 돌려주되 사본에는 넣지 않는다 */
    @Test
    fun writeResponseNotAppliedAfterMemberSwitch() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            service.create = {
                gate.await()
                routine(routineJson(id = 11, name = "새 루틴"), status = 201)
            }
            val draft =
                RoutineDraft(
                    "새 루틴",
                    listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
                )

            val created = async { repository.createRoutine(draft) }
            runCurrent()
            memberId = 2
            gate.complete(Unit)

            assertEquals(11L, created.await().id)
            assertTrue(dao.rows.isEmpty())
            assertEquals(0, dao.upsertCount)
        }

    /** T9. 로그아웃 정리 뒤 같은 회원이 다시 로그인하면 서버에서 다시 받는다(2.9장) */
    @Test
    fun sameMemberRefetchesAfterRelogin() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3))
            dao.deleteAll()
            memberId = null
            assertTrue(repository.getRoutines().isEmpty())

            memberId = MEMBER
            service.list = { routineList(listOf(routineJson(id = 3), routineJson(id = 8))) }
            repository.refreshRoutines()

            assertEquals(1, service.listCalls.size)
            assertEquals(listOf(3L, 8L), repository.getRoutines().map { it.id })
        }

    /**
     * 리뷰 A(T11). 갱신이 세대를 확인한 뒤 최종 회원 조회에서 멈춘 사이 삭제가 끝나도, 낡은 목록이 그 삭제를 되살리지 않는다.
     * 판단과 교체, 쓰기 반영이 같은 잠금 안에 있으므로 삭제는 갱신 교체 뒤에 반영된다
     */
    @Test
    fun refreshPausedAtFinalMemberCheckDoesNotUndoWrite() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
            val gate = CompletableDeferred<Unit>()
            service.list = {
                memberGate = gate
                routineList(listOf(routineJson(id = 3), routineJson(id = 5)))
            }
            service.delete = { deleted() }

            val refresh = launch { repository.refreshRoutines() }
            runCurrent()
            val delete = launch { repository.deleteRoutine(5) }
            runCurrent()
            gate.complete(Unit)
            refresh.join()
            delete.join()

            assertEquals(listOf(3L), repository.getRoutines().map { it.id })
        }

    /** 리뷰 B(T12). 수정·삭제 성공 응답을 기다리는 동안 회원이 바뀌거나 로그아웃하면 결과는 돌려주되 사본은 그대로 둔다 */
    @Test
    fun replaceAndDeleteNotAppliedAfterMemberChange() =
        runTest {
            val attempts: List<Pair<String, suspend () -> Unit>> =
                listOf(
                    "PUT" to { assertEquals(5L, repository.replaceRoutine(5, simpleDraft()).id) },
                    "DELETE" to { repository.deleteRoutine(5) },
                )
            for ((name, attempt) in attempts) {
                for (after in listOf(2L, null)) {
                    val gate = CompletableDeferred<Unit>()
                    service.replace = { _, _ ->
                        gate.await()
                        routine(routineJson(id = 5, name = "수정됨"))
                    }
                    service.delete = {
                        gate.await()
                        deleted()
                    }
                    assertWriteIgnoredWhenMemberBecomes("$name $after", after, gate, attempt)
                }
            }
        }

    /** 리뷰 B(T13). 수정·삭제의 WORKOUT_ROUTINE_NOT_FOUND 정리도 요청 중 회원이 바뀌거나 로그아웃하면 하지 않고, 오류는 전파한다 */
    @Test
    fun notFoundCleanupSkippedAfterMemberChange() =
        runTest {
            val attempts: List<Pair<String, suspend () -> Unit>> =
                listOf(
                    "PUT" to { expectNotFound { repository.replaceRoutine(5, simpleDraft()) } },
                    "DELETE" to { expectNotFound { repository.deleteRoutine(5) } },
                )
            for ((name, attempt) in attempts) {
                for (after in listOf(2L, null)) {
                    val gate = CompletableDeferred<Unit>()
                    service.replace = { _, _ ->
                        gate.await()
                        FakeRoutineWorkoutService.error(404, "WORKOUT_ROUTINE_NOT_FOUND")
                    }
                    service.delete = {
                        gate.await()
                        FakeRoutineWorkoutService.error(404, "WORKOUT_ROUTINE_NOT_FOUND")
                    }
                    assertWriteIgnoredWhenMemberBecomes("$name $after", after, gate, attempt)
                }
            }
        }

    /** 플랜 S15P31E101-490 T13. 추천 저장은 응답 루틴을 사본에 넣고, 실패하거나 그사이 회원이 바뀌면 사본을 건드리지 않는다 */
    @Test
    fun saveRecommendedUpsertsResponseOnly() =
        runTest {
            dao.rows = linkedMapOf(3L to stored(3))
            service.saveRecommended = { routineList(listOf(routineJson(id = 21, name = "전신 A"), routineJson(id = 22, name = "전신 B"))) }
            val choices =
                listOf(
                    RecommendedRoutineChoice("FULL_A", listOf(SlotChoice(1, 122), SlotChoice(3, 25))),
                    RecommendedRoutineChoice("FULL_B", listOf(SlotChoice(2, 61))),
                )

            val saved = repository.saveRecommendedRoutines(choices)

            val body = service.saveRecommendedBodies.single()
            assertEquals(listOf("FULL_A", "FULL_B"), body.routines.map { it.key })
            assertEquals(listOf(1, 3), body.routines[0].exercises.map { it.slot })
            assertEquals(listOf(122L, 25L), body.routines[0].exercises.map { it.exerciseId })
            assertEquals(listOf(21L, 22L), saved.map { it.id })
            assertEquals(listOf(3L, 21L, 22L), repository.getRoutines().map { it.id })

            service.saveRecommended = { FakeRoutineWorkoutService.error(400, "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE") }
            val e = expectApiException { repository.saveRecommendedRoutines(choices) }
            assertEquals("WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE", e.code)
            assertEquals(listOf(3L, 21L, 22L), repository.getRoutines().map { it.id })

            val gate = CompletableDeferred<Unit>()
            service.saveRecommended = {
                gate.await()
                routineList(listOf(routineJson(id = 31)))
            }
            assertWriteIgnoredWhenMemberBecomes("회원 바뀜", after = 2, gate = gate) { repository.saveRecommendedRoutines(choices) }
        }

    /** 추천 미리보기는 계약 값을 그대로 옮기고 사본을 건드리지 않는다 */
    @Test
    fun recommendationMapsResponse() =
        runTest {
            service.recommendation = { times, style ->
                assertEquals(4, times)
                assertEquals("SPLIT", style)
                retrofit2.Response.success(
                    NetworkJson.decodeFromString<ApiResponseRoutineRecommendationResponse>(
                        """{"success":true,"error":null,"data":{"style":"SPLIT","healthGoal":"GAIN","routines":[""" +
                            """{"key":"UPPER_A","name":"상체 A","timesPerWeek":1,"exercises":[""" +
                            """{"slot":7,"exerciseId":9001,"nameKo":"러닝머신","bodyPart":"CARDIO","recordType":"DURATION"}]}]}}""",
                    ),
                )
            }

            val result = repository.getRecommendation(4, WorkoutStyle.SPLIT)

            assertEquals(WorkoutStyle.SPLIT, result.style)
            assertEquals(HealthGoal.GAIN, result.healthGoal)
            assertEquals(listOf(RecommendedExercise(7, 9001, "러닝머신", BodyPart.CARDIO)), result.routines.single().exercises)
            assertTrue(dao.rows.isEmpty())
        }

    private suspend fun TestScope.assertWriteIgnoredWhenMemberBecomes(
        name: String,
        after: Long?,
        gate: CompletableDeferred<Unit>,
        attempt: suspend () -> Unit,
    ) {
        memberId = MEMBER
        dao.rows = linkedMapOf(3L to stored(3), 5L to stored(5))
        dao.upsertCount = 0

        val write = async { attempt() }
        runCurrent()
        memberId = after
        gate.complete(Unit)
        write.await()

        assertEquals(name, listOf(3L, 5L), dao.getAll(MEMBER).map { it.id })
        assertEquals(name, 0, dao.upsertCount)
    }

    private suspend fun expectNotFound(block: suspend () -> Unit) {
        val e = expectApiException(block)
        assertEquals(404, e.status)
        assertEquals("WORKOUT_ROUTINE_NOT_FOUND", e.code)
    }

    private fun simpleDraft() =
        RoutineDraft(
            "수정됨",
            listOf(RoutineExerciseDraft(null, 42, RecordType.REPS, WeightType.NONE, "90", listOf(SetTargetDraft(reps = "10")))),
        )

    private fun stored(
        id: Long,
        exercises: List<String> = listOf(exerciseJson(routineExerciseId = id * 10 + 1, exerciseId = 42, sortOrder = 1)),
        member: Long = MEMBER,
    ) = RoutineCacheEntity(id, member, routineJson(id, exercises = exercises))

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

private const val MEMBER = 1L
