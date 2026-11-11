package com.nyamnyam.feature.workout.ui.recorddetail

import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.generated.model.PersonalRecordListResponse
import com.nyamnyam.feature.workout.data.FakeWorkoutRecordRepository
import com.nyamnyam.feature.workout.data.PersonalRecordRepository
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
import org.junit.Assert.assertFalse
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
    fun `종목을_누르면_그_종목의_기록만_읽는다`() =
        runTest {
            val calls = mutableListOf<Long>()
            val personal =
                PersonalRecordRepository { id ->
                    calls += id
                    PersonalRecordListResponse(id, "서버 종목 이름", emptyList())
                }
            val session =
                routineRecord.copy(
                    performedExercises = listOf(pullUp, pullUp.copy(exerciseId = 42, exerciseName = "벤치프레스", sortOrder = 2)),
                )
            val vm =
                WorkoutRecordDetailViewModel(
                    FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(session)),
                    SavedStateHandle(
                        mapOf(
                            WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "a",
                        ),
                    ),
                    personal,
                )
            advanceUntilIdle()
            assertTrue(calls.isEmpty())
            vm.onExerciseClick(42, "벤치프레스")
            assertTrue(
                vm.uiState.value.personalRecords!!
                    .isLoading,
            )
            advanceUntilIdle()
            assertEquals(listOf(42L), calls)
            assertEquals(
                "서버 종목 이름",
                vm.uiState.value.personalRecords!!
                    .exerciseName,
            )
            assertFalse(
                vm.uiState.value.personalRecords!!
                    .failed,
            )
            assertFalse(
                vm.uiState.value.personalRecords!!
                    .isLoading,
            )
        }

    @Test
    fun `조회에_실패하면_실패를_알린다`() =
        runTest {
            val personal =
                PersonalRecordRepository {
                    throw ApiException(500, "UNKNOWN", "서버 오류")
                }
            val vm =
                WorkoutRecordDetailViewModel(
                    FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(routineRecord)),
                    SavedStateHandle(
                        mapOf(
                            WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "a",
                        ),
                    ),
                    personal,
                )
            advanceUntilIdle()
            vm.onExerciseClick(5, "풀업")
            advanceUntilIdle()
            assertTrue(
                vm.uiState.value.personalRecords!!
                    .failed,
            )
            assertFalse(
                vm.uiState.value.personalRecords!!
                    .isLoading,
            )
        }

    @Test
    fun routineRecordSeparatesScheduleAndPerformedAndCanShowPlan() =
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
            assertTrue(state.canShowPlan)

            viewModel.onShowPlan(true)
            assertTrue(viewModel.uiState.value.showPlan)
        }

    @Test
    fun freeWorkoutCannotShowPlan() =
        runTest {
            val free = routineRecord.copy(source = null, startExercises = emptyList())
            val repository = FakeWorkoutRecordRepository(detail = WorkoutRecordDetail.Found(free))
            val viewModel = viewModel(repository, serverId = WorkoutRecordDetailNavigation.NO_SERVER_ID)
            advanceUntilIdle()

            assertEquals(listOf("a" to null), repository.detailCalls)
            assertFalse(viewModel.uiState.value.canShowPlan)
            viewModel.onShowPlan(true)
            assertFalse(viewModel.uiState.value.showPlan)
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

    private fun viewModel(
        repository: FakeWorkoutRecordRepository,
        serverId: Long,
    ) = WorkoutRecordDetailViewModel(
        repository,
        SavedStateHandle(
            mapOf(WorkoutRecordDetailNavigation.ARG_CLIENT_ID to "a", WorkoutRecordDetailNavigation.ARG_SERVER_ID to serverId),
        ),
        PersonalRecordRepository { error("사용하지 않는 조회") },
    )
}
