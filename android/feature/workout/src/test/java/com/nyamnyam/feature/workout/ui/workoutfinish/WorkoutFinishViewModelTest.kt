package com.nyamnyam.feature.workout.ui.workoutfinish

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /** 수집을 붙여 둔다. WhileSubscribed라 구독자가 있어야 Repository를 읽는다 */
    private fun TestScope.viewModel(clientId: String): WorkoutFinishViewModel {
        val vm = WorkoutFinishViewModel(sessions, SavedStateHandle(mapOf(WorkoutFinishNavigation.ARG_CLIENT_ID to clientId)))
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.uiState.collect {} }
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
        val START: Instant = Instant.parse("2026-10-28T01:00:00Z")
    }
}
