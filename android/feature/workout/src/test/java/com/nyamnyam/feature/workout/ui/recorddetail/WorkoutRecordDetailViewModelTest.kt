package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutRecordDetail
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

/** 플랜 S15P31E101-117 T17 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutRecordDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val pullUp =
        SessionExercise(1, null, 5, "풀업", RecordType.WEIGHT_REPS, WeightType.ASSISTANCE, 90, skipped = false, sets = emptyList())
    private val routineRecord =
        WorkoutSession(
            clientId = "a",
            startedAt = Instant.parse("2026-10-27T10:02:00Z"),
            source = SessionSource(1, "상체 A", 3, LocalDate.of(2026, 10, 26)),
            startExercises = listOf(pullUp),
            performedExercises = listOf(pullUp.copy(originStartOrder = 1, skipped = true)),
            state = WorkoutSessionState.SAVED,
            endedAt = Instant.parse("2026-10-27T11:07:00Z"),
        )

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun routineRecordSeparatesScheduleAndPerformed() =
        runTest {
            val repository = FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(routineRecord))
            val viewModel = viewModel(repository, serverId = 9)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf("a" to 9L), repository.detailCalls)
            assertEquals(LocalDate.of(2026, 10, 26), state.session?.source?.scheduledDate)
            assertEquals(Instant.parse("2026-10-27T10:02:00Z"), state.session?.startedAt)
            assertTrue(
                state.session!!
                    .performedExercises
                    .single()
                    .skipped,
            )
        }

    @Test
    fun freeWorkoutReadsLocalOnly() =
        runTest {
            val free = routineRecord.copy(source = null, startExercises = emptyList())
            val repository = FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(free))
            val viewModel = viewModel(repository, serverId = WorkoutRecordDetailNavigation.NO_SERVER_ID)
            advanceUntilIdle()

            assertEquals(listOf("a" to null), repository.detailCalls)
            assertEquals(
                null,
                viewModel.uiState.value.session
                    ?.source,
            )
        }

    @Test
    fun offlineFailureAndRetry() =
        runTest {
            val repository = FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Offline)
            val viewModel = viewModel(repository, serverId = 9)
            advanceUntilIdle()
            assertEquals(RecordDetailFailure.OFFLINE, viewModel.uiState.value.failure)

            repository.detail = WorkoutRecordDetail.Found(routineRecord)
            viewModel.onRetry()
            advanceUntilIdle()
            assertEquals(routineRecord, viewModel.uiState.value.session)
        }

    /**
     * D25·D26. 서버는 무게 의미와 관계없이 무거울수록 새 PR로 판정한다. 보조 무게 종목의 새 PR은 더 쉬운 세트라 "새 기록"에서 빼고,
     * 일반 무게와 맨몸 추가 종목은 그대로 둔다
     */
    @Test
    fun assistanceNewRecordIsNotShown() =
        runTest {
            val bench = pullUp.copy(sortOrder = 2, exerciseId = 6, exerciseName = "벤치프레스", weightType = WeightType.EXTERNAL)
            val dips = pullUp.copy(sortOrder = 3, exerciseId = 7, exerciseName = "딥스", weightType = WeightType.ADDITIONAL)
            val record = routineRecord.copy(performedExercises = listOf(pullUp, bench, dips))
            val repository =
                FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(record, newRecordExerciseIds = setOf(5L, 6L, 7L)))
            val viewModel = viewModel(repository, serverId = 9)
            advanceUntilIdle()

            assertEquals(setOf(6L, 7L), viewModel.uiState.value.newRecordExerciseIds)
        }

    private fun viewModel(
        repository: FakeWorkoutRecordRepository,
        serverId: Long,
    ) = WorkoutRecordDetailViewModel(
        repository,
        SavedStateHandle(
            mapOf(WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "a", WorkoutRecordDetailNavigation.ARG_SERVER_ID to serverId),
        ),
    )
}
