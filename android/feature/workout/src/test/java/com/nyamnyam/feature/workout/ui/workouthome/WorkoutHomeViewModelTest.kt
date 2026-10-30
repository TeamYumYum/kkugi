package com.nyamnyam.feature.workout.ui.workouthome

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWeeklyWorkoutRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.BodyPart
import com.nyamnyam.feature.workout.data.model.Equipment
import com.nyamnyam.feature.workout.data.model.Exercise
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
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
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.time.Instant

/**
 * ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). Repository를 받게 되면 테스트 소스의 Fake 구현을 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutHomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialStateIsNotLoading() {
        runTest {
            val viewModel =
                WorkoutHomeViewModel(
                    FakeExerciseCatalogRepository(),
                    FakeRoutineRepository(),
                    FakeWorkoutSessionRepository(),
                    FakeWorkoutScheduleRepository(),
                    FakeWeeklyWorkoutRepository(),
                )

            assertFalse(viewModel.uiState.value.isLoading)
        }
    }

    @Test
    fun refreshFinishesLoading() {
        // 자리표시 테스트: 지금 ViewModel은 중단 지점 없이 로딩을 켜고 끄므로 끝 상태만 본다.
        // Repository 호출을 넣으면 Fake를 지연시켜 isLoading이 true였다가 false가 되는 전이를 단언하도록 바꾼다
        runTest {
            val viewModel =
                WorkoutHomeViewModel(
                    FakeExerciseCatalogRepository(),
                    FakeRoutineRepository(),
                    FakeWorkoutSessionRepository(),
                    FakeWorkoutScheduleRepository(),
                    FakeWeeklyWorkoutRepository(),
                )

            viewModel.onRefresh()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isLoading)
        }
    }

    @Test
    fun entryRefreshesCatalogOnceAndIgnoresFailure() {
        // D31: 운동 홈 진입 때 한 번 조용히 갱신한다. 오프라인이거나 저장에 실패해도 화면은 그대로다
        runTest {
            val failures = listOf(ApiException(status = null, code = ApiException.NETWORK), IllegalStateException("저장 공간 부족"))
            for (failure in failures) {
                val catalog = FakeExerciseCatalogRepository(refreshError = failure)

                val viewModel =
                    WorkoutHomeViewModel(
                        catalog,
                        FakeRoutineRepository(),
                        FakeWorkoutSessionRepository(),
                        FakeWorkoutScheduleRepository(),
                        FakeWeeklyWorkoutRepository(),
                    )
                advanceUntilIdle()

                assertEquals(1, catalog.refreshCount)
                assertFalse(viewModel.uiState.value.isLoading)
            }
        }
    }

    @Test
    fun selectedExerciseUpdatesTemporaryHomeState() =
        runTest {
            val exercise =
                Exercise(
                    42,
                    "바벨 벤치프레스",
                    "Barbell Bench Press",
                    BodyPart.CHEST,
                    Equipment.BARBELL,
                    RecordType.WEIGHT_REPS,
                    WeightType.EXTERNAL,
                )
            val viewModel =
                WorkoutHomeViewModel(
                    FakeExerciseCatalogRepository(exercises = listOf(exercise)),
                    FakeRoutineRepository(),
                    FakeWorkoutSessionRepository(),
                    FakeWorkoutScheduleRepository(),
                    FakeWeeklyWorkoutRepository(),
                )
            advanceUntilIdle()

            viewModel.onExerciseSelected(42)
            advanceUntilIdle()

            assertEquals(42L, viewModel.uiState.value.lastSelectedExerciseId)
            assertEquals(
                "바벨 벤치프레스",
                viewModel.uiState.value.selectedExercise
                    ?.nameKo,
            )
        }

    @Test
    fun homeEntryRefreshesRoutinesOnceAndIgnoresFailure() {
        // D32: 운동 홈 진입 때 카탈로그 뒤에 루틴 사본도 한 번 조용히 갱신한다. 실패해도 화면은 그대로다
        runTest {
            val failures = listOf(ApiException(status = null, code = ApiException.NETWORK), IllegalStateException("저장 공간 부족"))
            for (failure in failures) {
                val catalog = FakeExerciseCatalogRepository()
                val routines = FakeRoutineRepository(refreshError = failure)

                val viewModel =
                    WorkoutHomeViewModel(
                        catalog,
                        routines,
                        FakeWorkoutSessionRepository(),
                        FakeWorkoutScheduleRepository(),
                        FakeWeeklyWorkoutRepository(),
                    )
                advanceUntilIdle()

                assertEquals(1, catalog.refreshCount)
                assertEquals(1, routines.refreshCount)
                assertFalse(viewModel.uiState.value.isLoading)
            }
        }
    }

    @Test
    fun activeSession_showsResume() {
        // 플랜 S15P31E101-98 T16: 진행 중 세션이 있으면 이어 하기를 보이고, 복귀 때 다시 읽는다(D19·D21)
        runTest {
            val sessions = FakeWorkoutSessionRepository()
            val viewModel =
                WorkoutHomeViewModel(
                    FakeExerciseCatalogRepository(),
                    FakeRoutineRepository(),
                    sessions,
                    FakeWorkoutScheduleRepository(),
                    FakeWeeklyWorkoutRepository(),
                )

            viewModel.onResume()
            advanceUntilIdle()
            assertNull(viewModel.uiState.value.activeSession)

            val active = WorkoutSession("active", Instant.EPOCH, null, emptyList(), emptyList())
            sessions.active = active
            viewModel.onResume()
            advanceUntilIdle()
            assertEquals(active, viewModel.uiState.value.activeSession)
        }
    }
}
