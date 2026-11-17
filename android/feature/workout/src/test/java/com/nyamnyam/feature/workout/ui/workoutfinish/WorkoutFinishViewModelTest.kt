package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.NewBadgeResponse
import com.nyamnyam.core.network.generated.model.NewRecordResponse
import com.nyamnyam.feature.workout.data.DefaultWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService
import com.nyamnyam.feature.workout.data.FakeWeeklyGrowthService
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.WorkoutBadgeRepository
import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.Routine
import com.nyamnyam.feature.workout.data.model.RoutineExercise
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetTarget
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import com.nyamnyam.feature.workout.data.model.toSession
import com.nyamnyam.feature.workout.ui.routinelist.RoutineListViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-102 T1-T6. 가짜 Repository만 넘기므로 네트워크 대역이 없다. 운동 시간은 저장된 두 시각으로만 계산하므로 시계를 받지 않는다(플랜 결정 2).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutFinishViewModelTest {
    private val sessions = FakeWorkoutSessionRepository()
    private val weekly = FakeWeeklyWorkoutRepository()
    private val routines = FakeRoutineRepository()

    /** 본 것으로 적은 배지 종류를 부른 순서대로 쌓는다(S15P31E101-675) */
    private val badges =
        object : WorkoutBadgeRepository {
            val marked = mutableListOf<Set<String>>()

            override suspend fun markShown(codes: Set<String>) {
                marked += codes
            }
        }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `세션_행의_새_기록을_화면_모델로_낸다`() =
        runTest {
            val records =
                listOf(
                    NewRecordResponse(42, "벤치프레스", 8, BigDecimal("110.00")),
                    NewRecordResponse(43, "스쿼트", 10, BigDecimal("120")),
                )
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED).copy(newRecords = records))
            assertEquals(
                records,
                vm.uiState.value.result!!
                    .newRecords,
            )
        }

    /** 플랜 S15P31E101-644 T11. 화면이 보이면 판정 이력을 한 번 받아 주 표시를 내고, 실패하면 주 표시가 없으며 다시 보일 때 다시 받는다 */
    @Test
    fun `이력을_받아_주_표시를_내고_실패하면_비운다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            weekly.history = { WeeklyGoalHistory(LocalDate.parse("2026-10-28"), listOf(GoalHistoryWeek(LAST_MONDAY, true, 3))) }

            val vm = viewModel(ID)
            vm.onStop()
            vm.onStart()

            val weeks = vm.uiState.value.weeks!!
            assertEquals(5, weeks.size)
            assertEquals(FinishWeekState.DONE, weeks[3].state)
            assertEquals(FinishWeekState.CURRENT, weeks[4].state)
            assertEquals(1, weekly.getHistoryCount)

            val failing = FakeWeeklyWorkoutRepository(history = { throw ApiException(null, ApiException.NETWORK, "offline") })
            val offline = viewModel(ID, failing)
            assertNull(offline.uiState.value.weeks)
            offline.onStop()
            offline.onStart()
            assertEquals(2, failing.getHistoryCount)
        }

    @Test
    fun `결과가_없으면_새_기록이_비어_있다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            assertTrue(
                viewModel(ID)
                    .uiState.value.result!!
                    .newRecords
                    .isEmpty(),
            )
        }

    @Test
    fun `세션_행의_새_배지를_화면_모델로_낸다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED).copy(newBadges = newBadges))

            val result = viewModel(ID).uiState.value.result!!

            assertEquals(ID, result.clientId)
            assertEquals(newBadges, result.newBadges)
        }

    // S15P31E101-675. 시트로 띄우는 새 배지를 본 것으로 적어 성장 탭이 다시 띄우지 않게 한다. 결과가 바뀌지 않으면 다시 적지 않는다
    @Test
    fun `새_배지를_본_배지로_한_번_적는다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            viewModel(ID)
            assertTrue(badges.marked.isEmpty())

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED).copy(newBadges = newBadges))
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED).copy(newBadges = newBadges))

            assertEquals(listOf(newBadges.mapTo(mutableSetOf()) { it.code }), badges.marked)
        }

    @Test
    fun `결과가_없으면_새_배지가_비어_있다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))

            assertEquals(
                emptyList<NewBadgeResponse>(),
                viewModel(ID)
                    .uiState.value.result!!
                    .newBadges,
            )
        }

    @Test
    fun `전송이_끝나면_새_배지가_들어온다`() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            assertTrue(
                vm.uiState.value.result!!
                    .newBadges
                    .isEmpty(),
            )

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.UPLOADING))
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED).copy(newBadges = newBadges))

            assertEquals(
                newBadges,
                vm.uiState.value.result!!
                    .newBadges,
            )
        }

    /** T1 */
    @Test
    fun justFinished_showsResultWithoutServer() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)

            val state = vm.uiState.value
            assertFalse(state.isLoading)
            val result = state.result!!
            assertEquals("상체 A", result.routineName)
            assertEquals(WorkoutSessionState.PENDING_UPLOAD, result.uploadState)
            assertEquals(4, result.completedSets)
        }

    /** T2: 휴식을 포함한 시작부터 보정한 종료까지(D23) */
    @Test
    fun elapsedIsEndMinusStart() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)

            assertEquals(
                Duration.ofMinutes(65),
                vm.uiState.value.result
                    ?.elapsed,
            )
        }

    /** T3 */
    @Test
    fun followsUploadStateChanges() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            val seen = mutableListOf<WorkoutSessionState?>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                vm.uiState.collect { seen += it.result?.uploadState }
            }

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.UPLOADING))
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))

            assertEquals(
                listOf(WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.UPLOADING, WorkoutSessionState.SAVED),
                seen,
            )
        }

    /** T4 */
    @Test
    fun needsAttentionIsShown() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.NEEDS_ATTENTION))
            val vm = viewModel(ID)

            assertEquals(
                WorkoutSessionState.NEEDS_ATTENTION,
                vm.uiState.value.result
                    ?.uploadState,
            )
        }

    /** 플랜 S15P31E101-341 T8. 확인 필요의 거절 코드를 결과에 싣는다 */
    @Test
    fun needsAttentionCarriesRejectCode() =
        runTest {
            sessions.observed.value =
                mapOf(ID to finished(WorkoutSessionState.NEEDS_ATTENTION).copy(rejectCode = "WORKOUT_SESSION_DELETED"))
            val result = viewModel(ID).uiState.value.result!!

            assertEquals(WorkoutSessionState.NEEDS_ATTENTION, result.uploadState)
            assertEquals("WORKOUT_SESSION_DELETED", result.rejectCode)
        }

    /** T5: 없는 ID와 아직 진행 중인 세션은 찾을 수 없음이다 */
    @Test
    fun unknownOrInProgressIsNotFound() =
        runTest {
            sessions.observed.value =
                mapOf("running" to finished(WorkoutSessionState.IN_PROGRESS).copy(clientId = "running", endedAt = null))

            listOf("missing", "running").forEach { id ->
                val state = viewModel(id).uiState.value
                assertFalse(state.isLoading)
                assertNull(state.result)
            }
        }

    /** T6: 완료 세트가 없는 종목은 빼고, 부분 수행 종목은 완료 세트만 센다 */
    @Test
    fun summaryCountsOnlyCompletedSets() =
        runTest {
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val result = viewModel(ID).uiState.value.result!!

            assertEquals(listOf(FinishedExercise("벤치프레스", 3), FinishedExercise("랫 풀다운", 1)), result.exercises)
            assertEquals(4, result.completedSets)
        }

    /** S15P31E101-358 T13: 저장 전에는 마지막 서버 값과 대기를 보이고 다시 조회하지 않는다(Q-WORKOUT-19) */
    @Test
    fun pendingUploadShowsLastServerStreak() =
        runTest {
            weekly.lastStreakValue = WorkoutStreak(2, LAST_MONDAY)
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.UPLOADING))
            advanceUntilIdle()

            assertEquals(FinishStreak(2, null, StreakStatus.WAITING), vm.uiState.value.streak)
            assertEquals(0, weekly.getStreakCount)
        }

    /** 플랜 S15P31E101-668 T2: 저장 전 마지막 서버 값에는 그 값을 받은 시각을 함께 넘긴다(W8′-2) */
    @Test
    fun pendingUploadCarriesStreakCheckedAt() =
        runTest {
            val checkedAt = Instant.parse("2026-10-27T09:12:00Z")
            weekly.lastStreakValue = WorkoutStreak(3, LAST_MONDAY, checkedAt)
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            advanceUntilIdle()

            assertEquals(FinishStreak(3, null, StreakStatus.WAITING, checkedAt), vm.uiState.value.streak)
        }

    /** T14: 저장 완료가 되면 다시 조회해 서버의 새 값을 보인다 */
    @Test
    fun savedRefetchesStreak() =
        runTest {
            val goal = FakeWeeklyWorkoutRepository.configured(3, 3, counted = 3, achieved = true)
            weekly.lastStreakValue = WorkoutStreak(2, LAST_MONDAY)
            weekly.streak = { WorkoutStreak(3, FakeWeeklyWorkoutRepository.THIS_MONDAY) }
            weekly.goal = { goal }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)
            assertEquals(
                StreakStatus.WAITING,
                vm.uiState.value.streak
                    ?.status,
            )

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            advanceUntilIdle()

            assertEquals(FinishStreak(3, goal, StreakStatus.SHOWN), vm.uiState.value.streak)
            assertEquals(1, weekly.getStreakCount)
        }

    /** T15: 달성했는데 스트릭에 이번 주가 없으면 반영 중이다. 처음 조회 뒤 3번 더 보고 멈춘다(플랜 결정 6) */
    @Test
    fun savedButNotReflectedShowsReflecting() =
        runTest {
            val goal = FakeWeeklyWorkoutRepository.configured(3, 3, counted = 3, achieved = true)
            weekly.streak = { WorkoutStreak(2, LAST_MONDAY) }
            weekly.goal = { goal }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            val vm = viewModel(ID)
            advanceUntilIdle()

            assertEquals(FinishStreak(2, goal, StreakStatus.REFLECTING), vm.uiState.value.streak)
            assertEquals(4, weekly.getStreakCount)
        }

    /** T16: 받은 값이 없고 재조회도 실패하면 숫자 없이 대기다. 0주로 그리지 않는다 */
    @Test
    fun noServerValueOffline() =
        runTest {
            weekly.streak = { throw ApiException(status = null, code = ApiException.NETWORK) }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            val vm = viewModel(ID)
            advanceUntilIdle()

            val streak = vm.uiState.value.streak
            assertNotNull(streak)
            assertEquals(FinishStreak(null, null, StreakStatus.WAITING), streak)
        }

    /** 리뷰 F4: 화면이 가려지면 반영 중 재조회를 멈추고, 다시 보이면 처음부터 다시 조회한다 */
    @Test
    fun stopCancelsRetriesAndStartRefetches() =
        runTest {
            weekly.streak = { WorkoutStreak(2, LAST_MONDAY) }
            weekly.goal = { FakeWeeklyWorkoutRepository.configured(3, 3, counted = 3, achieved = true) }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            val vm = viewModel(ID)
            assertEquals(1, weekly.getStreakCount)

            vm.onStop()
            advanceUntilIdle()
            assertEquals(1, weekly.getStreakCount)

            weekly.streak = { WorkoutStreak(3, FakeWeeklyWorkoutRepository.THIS_MONDAY) }
            vm.onStart()
            advanceUntilIdle()
            assertEquals(2, weekly.getStreakCount)
            assertEquals(
                StreakStatus.SHOWN,
                vm.uiState.value.streak
                    ?.status,
            )
            assertEquals(
                3,
                vm.uiState.value.streak
                    ?.weeks,
            )
        }

    /** 리뷰 F4: 저장 뒤 조회가 연결 실패로 대기에 머물렀어도 화면에 돌아오면 다시 조회해 갱신한다. 확인한 값은 다시 부르지 않는다 */
    @Test
    fun returningAfterOfflineRefetchesOnce() =
        runTest {
            weekly.streak = { throw ApiException(status = null, code = ApiException.NETWORK) }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            val vm = viewModel(ID)
            advanceUntilIdle()
            assertEquals(
                StreakStatus.WAITING,
                vm.uiState.value.streak
                    ?.status,
            )

            weekly.streak = { WorkoutStreak(4, FakeWeeklyWorkoutRepository.THIS_MONDAY) }
            vm.onStop()
            vm.onStart()
            advanceUntilIdle()
            assertEquals(FinishStreak(4, FakeWeeklyWorkoutRepository.UNSET, StreakStatus.SHOWN), vm.uiState.value.streak)

            vm.onStop()
            vm.onStart()
            advanceUntilIdle()
            assertEquals(2, weekly.getStreakCount)
        }

    /** 리뷰 F4: 세션이 사라지면 진행 중 재조회를 멈춘다 */
    @Test
    fun sessionGoneStopsRetries() =
        runTest {
            weekly.streak = { WorkoutStreak(2, LAST_MONDAY) }
            weekly.goal = { FakeWeeklyWorkoutRepository.configured(3, 3, counted = 3, achieved = true) }
            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.SAVED))
            viewModel(ID)

            sessions.observed.value = emptyMap()
            advanceUntilIdle()

            assertEquals(1, weekly.getStreakCount)
        }

    /** 리뷰 F6: 내 루틴 진입이 실제 growth/me 조회로 받아 둔 값을 오프라인으로 끝낸 운동의 완료 화면이 대기와 함께 보인다 */
    @Test
    fun streakFetchedOnRoutineListIsShownWhilePending() =
        runTest {
            val growth = FakeWeeklyGrowthService(weeks = 2)
            val checkedAt = Instant.parse("2026-10-27T09:12:00Z")
            val repository =
                DefaultWeeklyWorkoutRepository(FakeWeeklyCoachingService(), growth, Clock.fixed(checkedAt, ZoneOffset.UTC)) { 1L }
            RoutineListViewModel(
                FakeRoutineRepository(),
                repository,
                FakeWorkoutScheduleRepository(),
                FakeWorkoutSessionRepository(),
            ).onResume()
            advanceUntilIdle()

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID, repository)
            advanceUntilIdle()

            assertEquals(FinishStreak(2, FakeWeeklyWorkoutRepository.UNSET, StreakStatus.WAITING, checkedAt), vm.uiState.value.streak)
            assertEquals(1, growth.calls)
        }

    /** S15P31E101-491 T8: 루틴으로 시작했고 완료 세트가 있을 때만 보인다. 화면을 열기만 해서는 루틴을 읽거나 쓰지 않는다 */
    @Test
    fun applyShownOnlyForRoutineWithCompletedSet() =
        runTest {
            sessions.observed.value =
                mapOf(
                    "free" to finished(WorkoutSessionState.PENDING_UPLOAD).copy(clientId = "free", source = null),
                    "none" to routineSession(benchRoutine()).copy(clientId = "none"),
                    ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")),
                )

            assertEquals(
                listOf(false, false, true),
                listOf("free", "none", ID).map {
                    viewModel(it)
                        .uiState.value.routineApply.visible
                },
            )
            assertEquals(0, routines.refreshCount)
            assertEquals(0, routines.replaceCount)
        }

    /** T9 */
    @Test
    fun applyReplacesRoutine() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            assertEquals(1, routines.refreshCount)
            assertEquals(1, routines.replaceCount)
            assertEquals(listOf("40", "0", "0"), weights(0))
            assertEquals(
                90,
                routines.routines
                    .single()
                    .exercises[0]
                    .restSeconds,
            )
            val apply = vm.uiState.value.routineApply
            assertEquals(RoutineApplyNotice.APPLIED, apply.notice)
            assertTrue(apply.visible)
            assertFalse(apply.enabled)
            // 결과 시트(W40)에 바뀐 목표를 줄마다 보이고, 닫으면 시트만 사라진다
            assertEquals(listOf(RoutineChange("운동", 1, "0", "40")), apply.applied?.changes)
            vm.onAppliedSheetDismissed()
            assertEquals(null, vm.uiState.value.routineApply.applied)
            assertEquals(RoutineApplyNotice.APPLIED, vm.uiState.value.routineApply.notice)
        }

    /** 화면 설계 2 W8′-2: 연결이 없어 전송을 기다리는 동안은 반영 줄을 막는다 */
    @Test
    fun pendingUploadBlocksApply() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            sessions.observed.value =
                mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")).copy(state = WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID)

            val apply = vm.uiState.value.routineApply
            assertTrue(apply.visible)
            assertFalse(apply.enabled)
            assertEquals(RoutineApplyBlock.OFFLINE, apply.blocked)
        }

    /** T10 */
    @Test
    fun addedExerciseIsNotApplied() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            val session = routineSession(benchRoutine(), 1 to listOf(1 to "40"))
            val added = session.performedExercises[0].copy(sortOrder = 2, originStartOrder = null, exerciseId = 99)
            sessions.observed.value = mapOf(ID to session.copy(performedExercises = session.performedExercises + added))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            assertEquals(
                listOf(42L),
                routines.routines
                    .single()
                    .exercises
                    .map { it.exerciseId },
            )
            assertEquals(listOf("40", "0", "0"), weights(0))
        }

    /** T11 */
    @Test
    fun duplicateExerciseMatchedBySortOrder() =
        runTest {
            val routine = Routine(7, "상체 A", listOf(bench(1), bench(2).copy(exerciseId = 43), bench(3)))
            routines.routines = mutableListOf(routine)
            sessions.observed.value = mapOf(ID to routineSession(routine, 3 to listOf(1 to "50")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            assertEquals(listOf("0", "0", "0"), weights(0))
            assertEquals(listOf("50", "0", "0"), weights(2))
        }

    /** T12: 확인하면 새로 받은 루틴의 바뀐 횟수 위에 무게만 쓴다 */
    @Test
    fun changedRoutineAsksBeforeOverwrite() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            routines.refreshedRoutines = listOf(benchRoutine(reps = 12))
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()
            assertTrue(vm.uiState.value.routineApply.confirming)
            // 확인 창은 무엇이 바뀌는지 종목·세트·값으로 적는다(W41)
            assertEquals(listOf(RoutineChange("운동", 1, "0", "40")), vm.uiState.value.routineApply.confirmChanges)
            vm.onApplyDismissed()
            assertFalse(vm.uiState.value.routineApply.confirming)
            assertEquals(0, routines.replaceCount)

            vm.onApplyToRoutine()
            vm.onApplyConfirmed()

            assertEquals(1, routines.replaceCount)
            assertEquals(listOf("40", "0", "0"), weights(0))
            assertEquals(
                listOf(12, 12, 12),
                routines.routines
                    .single()
                    .exercises[0]
                    .targets
                    .map { it.reps },
            )
            assertEquals(RoutineApplyNotice.APPLIED, vm.uiState.value.routineApply.notice)
        }

    /** T13 */
    @Test
    fun deletedRoutineShowsGone() =
        runTest {
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            val apply = vm.uiState.value.routineApply
            assertEquals(RoutineApplyNotice.GONE, apply.notice)
            // 줄은 남기고 회색으로 막아 이유를 적는다(화면 설계 2 W42)
            assertTrue(apply.visible)
            assertFalse(apply.enabled)
            assertEquals(RoutineApplyBlock.DELETED, apply.blocked)
            assertEquals(0, routines.replaceCount)
        }

    /** 리뷰 F2: 다른 기기에서 막 삭제해 쓰기가 404 WORKOUT_ROUTINE_NOT_FOUND면 삭제 안내와 버튼 숨김이다 */
    @Test
    fun replaceNotFoundShowsGone() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            routines.writeError = ApiException(status = 404, code = "WORKOUT_ROUTINE_NOT_FOUND")
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            val apply = vm.uiState.value.routineApply
            assertEquals(RoutineApplyNotice.GONE, apply.notice)
            // 줄은 남기고 회색으로 막아 이유를 적는다(화면 설계 2 W42)
            assertTrue(apply.visible)
            assertFalse(apply.enabled)
            assertEquals(RoutineApplyBlock.DELETED, apply.blocked)
            assertEquals(1, routines.replaceCount)
        }

    /** 리뷰 F2: 그 밖의 서버 오류는 반영 실패 안내이고 다시 누를 수 있다 */
    @Test
    fun otherErrorShowsFailed() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            routines.writeError = ApiException(status = 500, code = ApiException.UNKNOWN)
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            val apply = vm.uiState.value.routineApply
            assertEquals(RoutineApplyNotice.FAILED, apply.notice)
            assertTrue(apply.visible)
            assertTrue(apply.enabled)
        }

    /** T14 */
    @Test
    fun networkErrorShowsConnection() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            routines.refreshError = ApiException(status = null, code = ApiException.NETWORK)
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()
            assertEquals(RoutineApplyNotice.CONNECTION, vm.uiState.value.routineApply.notice)
            assertTrue(vm.uiState.value.routineApply.enabled)

            routines.refreshError = null
            vm.onApplyToRoutine()
            assertEquals(RoutineApplyNotice.APPLIED, vm.uiState.value.routineApply.notice)
            assertEquals(1, routines.replaceCount)
        }

    /** T15: 루틴의 40.0과 기록의 40은 같은 값이다 */
    @Test
    fun sameValuesDoNotWrite() =
        runTest {
            val routine = benchRoutine(weight = "40.0")
            routines.routines = mutableListOf(routine)
            sessions.observed.value = mapOf(ID to routineSession(routine, 1 to listOf(1 to "40", 2 to "40.00")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            assertEquals(RoutineApplyNotice.SAME, vm.uiState.value.routineApply.notice)
            assertEquals(0, routines.replaceCount)
        }

    /** T16: 시작 뒤 루틴 순서가 바뀌어 (순서, 운동 ID)가 맞는 종목이 없다 */
    @Test
    fun noMatchingExercise() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            routines.refreshedRoutines = listOf(Routine(7, "상체 A", listOf(bench(1).copy(exerciseId = 43), bench(2))))
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()
            vm.onApplyConfirmed()

            assertEquals(RoutineApplyNotice.NO_MATCH, vm.uiState.value.routineApply.notice)
            assertEquals(0, routines.replaceCount)
        }

    /** T16 보강: 대응하는 종목이 건너뛴 종목뿐이면 반영할 종목이 없다(D51) */
    @Test
    fun noMatchingWhenOnlySkipped() =
        runTest {
            routines.routines = mutableListOf(benchRoutine())
            val session = routineSession(benchRoutine(), 1 to listOf(1 to "40"))
            sessions.observed.value =
                mapOf(ID to session.copy(performedExercises = session.performedExercises.map { it.copy(skipped = true) }))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()

            assertEquals(RoutineApplyNotice.NO_MATCH, vm.uiState.value.routineApply.notice)
            assertEquals(0, routines.replaceCount)
        }

    /** S15P31E101-740: 안내가 떠 있을 때 다시 눌러도 결과가 올 때까지 안내가 남아 시트 높이가 흔들리지 않는다 */
    @Test
    fun retryKeepsNoticeUntilResult() =
        runTest {
            val routine = benchRoutine(weight = "40")
            routines.routines = mutableListOf(routine)
            sessions.observed.value = mapOf(ID to routineSession(routine, 1 to listOf(1 to "40")))
            val vm = viewModel(ID)
            vm.onApplyToRoutine()
            assertEquals(RoutineApplyNotice.SAME, vm.uiState.value.routineApply.notice)

            val gate = CompletableDeferred<Unit>()
            routines.beforeRefresh = { gate.await() }
            vm.onApplyToRoutine()
            assertEquals(RoutineApplyNotice.SAME, vm.uiState.value.routineApply.notice)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(RoutineApplyNotice.SAME, vm.uiState.value.routineApply.notice)
        }

    /** T17 */
    @Test
    fun doubleTapWritesOnce() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            routines.routines = mutableListOf(benchRoutine())
            routines.beforeRefresh = { gate.await() }
            sessions.observed.value = mapOf(ID to routineSession(benchRoutine(), 1 to listOf(1 to "40")))
            val vm = viewModel(ID)

            vm.onApplyToRoutine()
            assertFalse(vm.uiState.value.routineApply.enabled)
            vm.onApplyToRoutine()
            gate.complete(Unit)
            advanceUntilIdle()
            vm.onApplyToRoutine()

            assertEquals(1, routines.refreshCount)
            assertEquals(1, routines.replaceCount)
            assertFalse(vm.uiState.value.routineApply.confirming)
        }

    private fun weights(exerciseIndex: Int) =
        routines.routines
            .single()
            .exercises[exerciseIndex]
            .targets
            .map { it.weightKg?.toPlainString() }

    private fun bench(
        order: Int,
        weight: String = "0",
        reps: Int = 10,
    ) = RoutineExercise(
        routineExerciseId = order.toLong(),
        exerciseId = 42,
        sortOrder = order,
        restSeconds = 90,
        recordType = RecordType.WEIGHT_REPS,
        weightType = WeightType.EXTERNAL,
        targets = (1..3).map { SetTarget(it, BigDecimal(weight), reps, null) },
    )

    /** 루틴 7 "상체 A". 벤치 한 종목, 목표 3세트 */
    private fun benchRoutine(
        weight: String = "0",
        reps: Int = 10,
    ) = Routine(7, "상체 A", listOf(bench(1, weight, reps)))

    /** [routine]으로 시작해 끝낸 세션. [done]은 (종목 순서, [(세트 번호, 무게)])로 완료한 세트다 */
    private fun routineSession(
        routine: Routine,
        vararg done: Pair<Int, List<Pair<Int, String>>>,
    ): WorkoutSession {
        val session = routine.toSession(routine.exercises.associate { it.exerciseId to "운동" }, ID, START)!!
        val completed = done.toMap()
        return session.copy(
            performedExercises =
                session.performedExercises.map { exercise ->
                    val weights = completed[exercise.sortOrder]?.toMap().orEmpty()
                    exercise.copy(
                        sets =
                            exercise.sets.map { set ->
                                weights[set.setNo]?.let {
                                    set.copy(
                                        actual = SetValues(BigDecimal(it), 10),
                                        status = SetStatus.COMPLETED,
                                        completedAt = START.plusSeconds(60),
                                    )
                                } ?: set
                            },
                    )
                },
            // 반영은 연결된 상태(전송 중)에서 누른다. 전송 대기면 줄이 막힌다(W8′-2)
            state = WorkoutSessionState.UPLOADING,
            endedAt = START.plus(Duration.ofMinutes(30)),
        )
    }

    /** 수집을 붙여 둔다. WhileSubscribed라 구독자가 있어야 Repository를 읽는다 */
    private fun TestScope.viewModel(
        clientId: String,
        repository: WeeklyWorkoutRepository = weekly,
    ): WorkoutFinishViewModel {
        val vm =
            WorkoutFinishViewModel(
                sessions,
                repository,
                routines,
                badges,
                SavedStateHandle(
                    mapOf(
                        WorkoutFinishNavigation.ARG_CLIENT_ID to clientId,
                    ),
                ),
            )
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
        // Route가 화면이 보일 때 부르는 것과 같다(리뷰 F4)
        vm.onStart()
        return vm
    }

    /** 10:00 시작, 11:05 종료. 벤치 3세트 완료, 랫 풀다운 1세트 완료 뒤 건너뜀, 스쿼트 완료 없이 건너뜀 */
    private fun finished(state: WorkoutSessionState) =
        WorkoutSession(
            clientId = ID,
            startedAt = START,
            source = SessionSource(routineId = 7, routineName = "상체 A"),
            startExercises = emptyList(),
            performedExercises =
                listOf(
                    exercise(1, "벤치프레스", skipped = false, SetStatus.COMPLETED, SetStatus.COMPLETED, SetStatus.COMPLETED),
                    exercise(2, "랫 풀다운", skipped = true, SetStatus.COMPLETED, SetStatus.SKIPPED),
                    exercise(3, "스쿼트", skipped = true, SetStatus.SKIPPED, SetStatus.SKIPPED),
                ),
            state = state,
            endedAt = START.plus(Duration.ofMinutes(65)),
        )

    private fun exercise(
        order: Int,
        name: String,
        skipped: Boolean,
        vararg statuses: SetStatus,
    ) = SessionExercise(
        sortOrder = order,
        originStartOrder = null,
        exerciseId = order.toLong(),
        exerciseName = name,
        recordType = RecordType.REPS,
        weightType = WeightType.NONE,
        restSeconds = 60,
        skipped = skipped,
        sets =
            statuses.mapIndexed { i, status ->
                val done = status == SetStatus.COMPLETED
                SessionSet(
                    setNo = i + 1,
                    originStartSetNo = null,
                    target = SetValues(reps = 10),
                    actual = if (done) SetValues(reps = 10) else null,
                    status = status,
                    completedAt = if (done) START.plusSeconds(60L * (i + 1)) else null,
                )
            },
    )

    private companion object {
        val newBadges: List<NewBadgeResponse> =
            NetworkJson.decodeFromString(
                """[{"code":"FIRST_WORKOUT","name":"첫 운동","description":"첫 운동 기록","category":"WORKOUT",
                    "conditionKind":"FIRST_RECORD","threshold":1,"earnedAt":"2026-11-10T10:00:00+09:00"}]""",
            )
        const val ID = "finished"
        val LAST_MONDAY = FakeWeeklyWorkoutRepository.THIS_MONDAY.minusWeeks(1)
        val START: Instant = Instant.parse("2026-10-28T01:00:00Z")
    }
}
