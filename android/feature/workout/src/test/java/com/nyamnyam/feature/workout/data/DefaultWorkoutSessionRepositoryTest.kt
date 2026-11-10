package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.core.network.generated.model.WorkoutSessionExerciseRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionSetRequest
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import kotlin.coroutines.CoroutineContext

/** 플랜 S15P31E101-112 T7-T10·T12, S15P31E101-326 T1-T5 */
class DefaultWorkoutSessionRepositoryTest {
    private val dao = FakeWorkoutSessionDao()
    private var memberId: Long? = 1
    private val dispatcher = RecordingDispatcher()
    private val repository = DefaultWorkoutSessionRepository(dao, FakeRecordWorkoutService(), { memberId }, Clock.systemUTC(), dispatcher)

    @Test
    fun `관찰이_남긴_새_기록과_새_뱃지를_낸다`() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))
            repository.recordUploadResult("s1", newRecords, newBadges)
            repository.setUploadState("s1", WorkoutSessionState.SAVED)

            val observed = checkNotNull(repository.observeSession("s1").first())

            assertEquals(newRecords, observed.newRecords)
            assertEquals(newBadges, observed.newBadges)
        }

    @Test
    fun `결과가_없는_행은_빈_목록을_낸다`() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))

            val observed = checkNotNull(repository.observeSession("s1").first())

            assertTrue(observed.newRecords.isEmpty())
            assertTrue(observed.newBadges.isEmpty())
        }

    @Test
    fun `다른_회원의_행에는_결과를_쓰지_않는다`() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))
            val before = dao.rows.getValue("s1")
            memberId = 2

            repository.recordUploadResult("s1", newRecords, newBadges)

            assertEquals(before, dao.rows.getValue("s1"))
        }

    private val newRecords: List<NewRecordResponse> =
        NetworkJson.decodeFromString(
            """[{"exerciseId":42,"exerciseName":"벤치프레스","reps":10,"weightKg":60.25}]""",
        )
    private val newBadges: List<NewBadgeResponse> =
        NetworkJson.decodeFromString(
            """[{"code":"FIRST_WORKOUT","name":"첫 운동","description":"첫 운동 기록","category":"WORKOUT",
                "conditionKind":"FIRST_RECORD","threshold":1,"earnedAt":"2026-11-10T10:00:00+09:00"}]""",
        )

    /**
     * -326 리뷰 F2(1)·F1. 한 세션에 같은 종목이 sortOrder와 다른 저장 순서로 셋 있다. 가장 앞선 종목은 모두 건너뛰었으므로
     * 완료 세트가 있는 다음 순번을 고른다. 해석은 주입한 디스패처에서 한다
     */
    @Test
    fun lastPerformed_duplicateExercisePicksFirstPerformedBySortOrder() =
        runTest {
            ended(
                "s",
                START,
                bench(SetStatus.COMPLETED, reps = 3).copy(sortOrder = 3),
                bench(SetStatus.SKIPPED, reps = 0).copy(sortOrder = 1),
                bench(SetStatus.COMPLETED, reps = 2).copy(sortOrder = 2),
            )

            val picked = repository.getLastPerformed(setOf(42)).exercises.getValue(42)
            assertEquals(2, picked.sortOrder)
            assertEquals(
                2,
                picked.sets
                    .single()
                    .actual
                    ?.reps,
            )
            assertTrue(dispatcher.dispatched)
        }

    @Test
    fun loggedOutSeesNothing() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))
            repository.start(session(clientId = "s2"))
            memberId = null

            assertNull(repository.getActiveSession())
            assertTrue(repository.getUnsentSessions().isEmpty())
            assertFalse(repository.start(session(clientId = "s3")))
            repository.updateActive(session(clientId = "s2").copy(position = SessionPosition(2, 1)))
            repository.cancel("s2")

            assertNull(dao.rows["s3"])
            assertNull(dao.rows.getValue("s2").currentExerciseOrder)
            // 숨긴 기록은 지우지 않는다
            assertEquals(setOf("s1", "s2"), dao.rows.keys)
        }

    /** 플랜 S15P31E101-102 T10: 관찰도 구독할 때의 현재 회원 행만 낸다 */
    @Test
    fun observeSessionOnlyForCurrentMember() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))

            assertEquals(WorkoutSessionState.PENDING_UPLOAD, repository.observeSession("s1").first()?.state)
            memberId = 2
            assertNull(repository.observeSession("s1").first())
            memberId = null
            assertNull(repository.observeSession("s1").first())
        }

    @Test
    fun sameMemberRelogin() =
        runTest {
            val saved = session().copy(position = SessionPosition(1, 2))
            repository.start(saved)

            memberId = null
            assertNull(repository.getActiveSession())
            memberId = 2
            assertNull(repository.getActiveSession())
            assertTrue(repository.start(session(clientId = "b1")))
            memberId = 1

            assertEquals(saved, repository.getActiveSession())
        }

    @Test
    fun roundTripKeepsUploadFields() =
        runTest {
            val full = fullSession()
            repository.start(full)
            // 마지막 완료 세트와 같은 순간(소수 6자리)에 종료한다(리뷰 F1)
            repository.finish(full.clientId, LAST_COMPLETED)

            val restored = repository.getUnsentSessions().single()
            assertEquals(full.copy(state = WorkoutSessionState.PENDING_UPLOAD, endedAt = LAST_COMPLETED, rest = null), restored)
            assertFalse(
                restored.endedAt!!.isBefore(
                    restored.performedExercises
                        .flatMap { it.sets }
                        .mapNotNull { it.completedAt }
                        .max(),
                ),
            )

            // 저장된 JSON은 업로드 계약 DTO로 그대로 읽힌다
            val row = dao.rows.getValue(full.clientId)
            val performed = NetworkJson.decodeFromString<List<WorkoutSessionExerciseRequest>>(row.performedExercises)
            val start = NetworkJson.decodeFromString<List<WorkoutSessionExerciseRequest>>(row.startExercises)
            assertEquals(2, start.size)
            assertEquals(listOf(1, 2, 3), performed.map { it.sortOrder })
            assertEquals(listOf(1, 2, null), performed.map { it.originStartOrder })
            assertEquals(listOf(false, true, false), performed.map { it.skipped })
            assertEquals(WorkoutSessionExerciseRequest.WeightType.ASSISTANCE, performed[1].weightType)
            val bench = performed[0].sets
            assertEquals(WorkoutSessionSetRequest.Status.COMPLETED, bench[0].status)
            assertEquals(BigDecimal("62.25"), bench[0].actual!!.weightKg)
            assertEquals("2026-10-26T10:05:00+09:00", bench[0].completedAt)
            assertEquals(listOf(1, null), bench.map { it.originStartSetNo })
            assertNull(bench[1].actual)
            assertEquals(WorkoutSessionSetRequest.Status.SKIPPED, performed[1].sets[1].status)
            assertEquals(45, performed[2].sets[0].actual!!.durationSeconds)
            assertEquals("2026-10-26T10:20:00.123456+09:00", performed[2].sets[0].completedAt)
            assertEquals(performed[2].sets[0].completedAt, row.endedAt)
            assertEquals(1L, row.routineId)
            assertEquals("상체 A", row.routineName)
            assertEquals(11L, row.scheduleId)
            assertEquals("2026-10-26", row.scheduledDate)
        }

    @Test
    fun updateKeepsStartConfig() =
        runTest {
            val full = fullSession()
            repository.start(full)
            val changed =
                full.copy(
                    startExercises = emptyList(),
                    source = null,
                    performedExercises = full.performedExercises.take(1),
                    position = SessionPosition(1, 2),
                    rest = null,
                )
            repository.updateActive(changed)

            val restored = repository.getActiveSession()!!
            assertEquals(full.startExercises, restored.startExercises)
            assertEquals(full.source, restored.source)
            assertEquals(changed.performedExercises, restored.performedExercises)
            assertEquals(SessionPosition(1, 2), restored.position)
            assertNull(restored.rest)
        }

    @Test
    fun finishThenUnsent() =
        runTest {
            val completed = SessionSet(1, null, SetValues(reps = 10), SetValues(reps = 10), SetStatus.COMPLETED, LAST_COMPLETED)
            repository.start(
                session().copy(
                    performedExercises = listOf(exercise(1, null, 5, "푸시업", RecordType.REPS, WeightType.NONE, listOf(completed))),
                ),
            )
            repository.finish("s1", LAST_COMPLETED)

            assertNull(repository.getActiveSession())
            val ended = repository.getUnsentSessions().single()
            assertEquals(LAST_COMPLETED, ended.endedAt)
            assertFalse(
                ended.endedAt!!.isBefore(
                    ended.performedExercises
                        .single()
                        .sets
                        .single()
                        .completedAt,
                ),
            )
            assertEquals(1, dao.countUnsent(1))

            repository.setUploadState("s1", WorkoutSessionState.SAVED)
            assertTrue(repository.getUnsentSessions().isEmpty())
            // 종료 뒤에는 새 운동을 시작할 수 있다
            assertTrue(repository.start(session(clientId = "s2")))
            assertNotNull(repository.getActiveSession())
        }

    @Test
    fun oneActivePerMemberAndCancel() =
        runTest {
            assertTrue(repository.start(session()))
            assertFalse(repository.start(session(clientId = "s2")))

            repository.cancel("s1")

            assertNull(repository.getActiveSession())
            assertTrue(dao.rows.isEmpty())
        }

    /** 플랜 S15P31E101-341 T6. 확인 필요의 거절 코드가 세션까지 오고, 다른 상태로 바꾸면 지워진다 */
    @Test
    fun rejectCodeRoundTrips() =
        runTest {
            repository.start(session())
            repository.finish("s1", START.plusSeconds(600))

            repository.setUploadState("s1", WorkoutSessionState.NEEDS_ATTENTION, "INVALID_INPUT")
            assertEquals("INVALID_INPUT", repository.observeSession("s1").first()?.rejectCode)

            repository.setUploadState("s1", WorkoutSessionState.PENDING_UPLOAD)
            assertNull(repository.observeSession("s1").first()?.rejectCode)
        }

    @Test(expected = IllegalArgumentException::class)
    fun uploadStateCannotReturnToInProgress() =
        runTest {
            repository.setUploadState("s1", WorkoutSessionState.IN_PROGRESS)
        }

    /** 플랜 S15P31E101-326 T1. 같은 종목을 수행한 종료 세션 가운데 시작이 늦은 것 */
    @Test
    fun lastPerformed_picksLatestEnded() =
        runTest {
            ended("old", START, bench(SetStatus.COMPLETED, reps = 6))
            ended("new", START.plusSeconds(86_400), bench(SetStatus.COMPLETED, reps = 8))

            assertEquals(
                8,
                repository
                    .getLastPerformed(setOf(42))
                    .exercises
                    .getValue(42)
                    .sets
                    .single()
                    .actual
                    ?.reps,
            )
        }

    /** T2. 진행 중 세션은 더 최신이어도 보지 않는다 */
    @Test
    fun lastPerformed_ignoresInProgress() =
        runTest {
            ended("old", START, bench(SetStatus.COMPLETED, reps = 6))
            repository.start(
                session(
                    "active",
                ).copy(startedAt = START.plusSeconds(86_400), performedExercises = listOf(bench(SetStatus.COMPLETED, reps = 9))),
            )

            assertEquals(
                6,
                repository
                    .getLastPerformed(setOf(42))
                    .exercises
                    .getValue(42)
                    .sets
                    .single()
                    .actual
                    ?.reps,
            )
        }

    /** T3. 다른 회원의 기록은 보지 않는다 */
    @Test
    fun lastPerformed_ignoresOtherMember() =
        runTest {
            memberId = 2
            ended("other", START, bench(SetStatus.COMPLETED, reps = 6))
            memberId = 1

            assertTrue(repository.getLastPerformed(setOf(42)).exercises.isEmpty())
        }

    /** T4. 모든 세트를 건너뛴 종목은 수행이 아니므로 그 전 세션으로 내려간다 */
    @Test
    fun lastPerformed_skipsAllSkipped() =
        runTest {
            ended("old", START, bench(SetStatus.COMPLETED, reps = 6))
            ended("new", START.plusSeconds(86_400), bench(SetStatus.SKIPPED, reps = 0))

            assertEquals(
                6,
                repository
                    .getLastPerformed(setOf(42))
                    .exercises
                    .getValue(42)
                    .sets
                    .single()
                    .actual
                    ?.reps,
            )
        }

    /** T5. 이력이 없거나 로그아웃 상태면 결과가 없다 */
    @Test
    fun lastPerformed_emptyWithoutHistoryOrMember() =
        runTest {
            ended("old", START, bench(SetStatus.COMPLETED, reps = 6))

            assertTrue(repository.getLastPerformed(setOf(7)).exercises.isEmpty())
            memberId = null
            assertTrue(repository.getLastPerformed(setOf(42)).exercises.isEmpty())
        }

    private suspend fun ended(
        clientId: String,
        startedAt: Instant,
        vararg exercises: SessionExercise,
    ) {
        repository.start(session(clientId).copy(startedAt = startedAt, performedExercises = exercises.toList()))
        repository.finish(clientId, startedAt.plusSeconds(600))
    }

    /** 벤치(42) 1세트. 완료면 60kg × [reps]회가 실제값이다 */
    private fun bench(
        status: SetStatus,
        reps: Int,
    ): SessionExercise {
        val done = status == SetStatus.COMPLETED
        val set =
            SessionSet(
                1,
                null,
                SetValues(BigDecimal("60"), 8),
                if (done) SetValues(BigDecimal("60"), reps) else null,
                status,
                if (done) START else null,
            )
        return exercise(1, null, 42, "바벨 벤치프레스", RecordType.WEIGHT_REPS, WeightType.EXTERNAL, listOf(set))
    }

    private fun session(clientId: String = "s1") =
        WorkoutSession(
            clientId = clientId,
            startedAt = START,
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
        )

    /** 루틴·일정 출처, 시작 2종목, 종료 구성에 부분 건너뜀·보조 중량·추가 시간 종목이 있는 세션 */
    private fun fullSession(): WorkoutSession {
        val benchStart =
            exercise(
                1,
                null,
                42,
                "바벨 벤치프레스",
                RecordType.WEIGHT_REPS,
                WeightType.EXTERNAL,
                listOf(pending(1, null, SetValues(BigDecimal("60.00"), 8))),
            )
        val pullUpStart =
            exercise(
                2,
                null,
                77,
                "어시스트 풀업",
                RecordType.WEIGHT_REPS,
                WeightType.ASSISTANCE,
                listOf(pending(1, null, SetValues(BigDecimal("20"), 10)), pending(2, null, SetValues(BigDecimal("20"), 10))),
            )
        val performed =
            listOf(
                benchStart.copy(
                    originStartOrder = 1,
                    sets =
                        listOf(
                            SessionSet(
                                1,
                                1,
                                SetValues(BigDecimal("60.00"), 8),
                                SetValues(BigDecimal("62.25"), 7),
                                SetStatus.COMPLETED,
                                START.plusSeconds(300),
                            ),
                            pending(2, null, SetValues(BigDecimal("60.00"), 8)),
                        ),
                ),
                pullUpStart.copy(
                    originStartOrder = 2,
                    skipped = true,
                    sets =
                        listOf(
                            SessionSet(
                                1,
                                1,
                                SetValues(BigDecimal("20"), 10),
                                SetValues(BigDecimal("20"), 10),
                                SetStatus.COMPLETED,
                                START.plusSeconds(900),
                            ),
                            SessionSet(2, 2, SetValues(BigDecimal("20"), 10), null, SetStatus.SKIPPED, null),
                        ),
                ),
                exercise(
                    3,
                    null,
                    90,
                    "플랭크",
                    RecordType.DURATION,
                    WeightType.NONE,
                    listOf(
                        SessionSet(
                            1,
                            null,
                            SetValues(durationSeconds = 60),
                            SetValues(durationSeconds = 45),
                            SetStatus.COMPLETED,
                            LAST_COMPLETED,
                        ),
                    ),
                ),
            )
        return WorkoutSession(
            clientId = "full",
            startedAt = START,
            source = SessionSource(routineId = 1, routineName = "상체 A", scheduleId = 11, scheduledDate = LocalDate.of(2026, 10, 26)),
            startExercises = listOf(benchStart, pullUpStart),
            performedExercises = performed,
            position = SessionPosition(3, 1),
            rest = SessionRest(START.plusSeconds(1290), 3, 1),
        )
    }

    private fun exercise(
        order: Int,
        origin: Int?,
        exerciseId: Long,
        name: String,
        recordType: RecordType,
        weightType: WeightType,
        sets: List<SessionSet>,
    ) = SessionExercise(order, origin, exerciseId, name, recordType, weightType, 90, false, sets)

    private fun pending(
        setNo: Int,
        origin: Int?,
        target: SetValues,
    ) = SessionSet(setNo, origin, target, null, SetStatus.PENDING, null)

    private companion object {
        /** 2026-10-26 10:00 한국 시각 */
        val START: Instant = Instant.parse("2026-10-26T01:00:00Z")

        /** 소수 6자리 완료 시각. 밀리초로 자르면 같은 순간의 종료가 완료보다 앞선다(리뷰 F1) */
        val LAST_COMPLETED: Instant = START.plusSeconds(1200).plusNanos(123_456_000)
    }
}

/** 바로 실행하며 쓰였는지만 남긴다. 이전 기록 해석이 주입한 디스패처로 옮겨 가는지 본다(-326 리뷰 F1) */
private class RecordingDispatcher : CoroutineDispatcher() {
    var dispatched = false

    override fun dispatch(
        context: CoroutineContext,
        block: Runnable,
    ) {
        dispatched = true
        block.run()
    }
}
