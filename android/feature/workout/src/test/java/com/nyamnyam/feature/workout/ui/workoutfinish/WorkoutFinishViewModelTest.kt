package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.DefaultWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyCoachingService
import com.nyamnyam.feature.workout.data.FakeWeeklyGrowthService
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.WeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import com.nyamnyam.feature.workout.ui.routinelist.RoutineListViewModel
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
import org.junit.Before
import org.junit.Test
import java.time.Duration
import java.time.Instant

/**
 * 플랜 S15P31E101-102 T1-T6. 가짜 Repository만 넘기므로 네트워크 대역이 없다. 운동 시간은 저장된 두 시각으로만 계산하므로 시계를 받지 않는다(플랜 결정 2).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutFinishViewModelTest {
    private val sessions = FakeWorkoutSessionRepository()
    private val weekly = FakeWeeklyWorkoutRepository()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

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
            val repository = DefaultWeeklyWorkoutRepository(FakeWeeklyCoachingService(), growth) { 1L }
            RoutineListViewModel(FakeRoutineRepository(), repository).onResume()
            advanceUntilIdle()

            sessions.observed.value = mapOf(ID to finished(WorkoutSessionState.PENDING_UPLOAD))
            val vm = viewModel(ID, repository)
            advanceUntilIdle()

            assertEquals(FinishStreak(2, FakeWeeklyWorkoutRepository.UNSET, StreakStatus.WAITING), vm.uiState.value.streak)
            assertEquals(1, growth.calls)
        }

    /** 수집을 붙여 둔다. WhileSubscribed라 구독자가 있어야 Repository를 읽는다 */
    private fun TestScope.viewModel(
        clientId: String,
        repository: WeeklyWorkoutRepository = weekly,
    ): WorkoutFinishViewModel {
        val vm = WorkoutFinishViewModel(sessions, repository, SavedStateHandle(mapOf(WorkoutFinishNavigation.ARG_CLIENT_ID to clientId)))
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
        const val ID = "finished"
        val LAST_MONDAY = FakeWeeklyWorkoutRepository.THIS_MONDAY.minusWeeks(1)
        val START: Instant = Instant.parse("2026-10-28T01:00:00Z")
    }
}
