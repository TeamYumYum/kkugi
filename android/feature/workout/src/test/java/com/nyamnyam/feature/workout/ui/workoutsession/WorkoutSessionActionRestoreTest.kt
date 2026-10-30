package com.nyamnyam.feature.workout.ui.workoutsession

import android.annotation.SuppressLint
import androidx.lifecycle.SavedStateHandle
import com.nyamnyam.feature.workout.data.FakeExerciseCatalogRepository
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutScheduleRepository
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.RecordType
import com.nyamnyam.feature.workout.data.model.SessionExercise
import com.nyamnyam.feature.workout.data.model.SessionPosition
import com.nyamnyam.feature.workout.data.model.SessionSet
import com.nyamnyam.feature.workout.data.model.SessionSource
import com.nyamnyam.feature.workout.data.model.SetStatus
import com.nyamnyam.feature.workout.data.model.SetValues
import com.nyamnyam.feature.workout.data.model.WeightType
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * 플랜 S15P31E101-365 T10(리뷰 F2). 끝내기·취소 요청의 처리 표시가 실제 저장 상태(Bundle)로 저장·복원되는지 본다.
 * 프로세스 재생성은 저장한 상태로 새 SavedStateHandle과 ViewModel을 만드는 것으로 대신한다. Bundle이 필요해 Robolectric으로 돈다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class WorkoutSessionActionRestoreTest {
    private val dispatcher = StandardTestDispatcher()
    private val now = Instant.parse("2026-10-28T10:00:00Z")
    private val active = session()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun finishDismissed_staysAndIsNotReopenedAfterRestore() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = active)
            val saved = handle(WorkoutSessionNavigation.ACTION_FINISH)
            val vm = viewModel(sessions, saved)
            advanceUntilIdle()
            vm.onFinishDismiss()
            val restored = viewModel(sessions, saved.restored())
            advanceUntilIdle()

            listOf(vm, restored).forEach { assertClosed(it) }
            assertTrue(sessions.finished.isEmpty())
            assertTrue(sessions.updates.isEmpty())
        }

    @Test
    fun cancelDismissed_staysAndIsNotReopenedAfterRestore() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = active)
            val saved = handle(WorkoutSessionNavigation.ACTION_CANCEL)
            val vm = viewModel(sessions, saved)
            advanceUntilIdle()
            vm.onCancelDialogDismiss()
            val restored = viewModel(sessions, saved.restored())
            advanceUntilIdle()

            listOf(vm, restored).forEach { assertClosed(it) }
            assertTrue(sessions.cancelled.isEmpty())
        }

    /** 뒤로 나가면 그 항목의 저장 상태는 버려진다. 다음 이어 하기는 확인이 없고, 새 요청은 한 번만 띄운다 */
    @Test
    fun afterLeaving_plainResumeHasNoDialog_newRequestOpensOnce() =
        runTest {
            val sessions = FakeWorkoutSessionRepository(active = active)
            viewModel(sessions, handle(WorkoutSessionNavigation.ACTION_CANCEL))
            advanceUntilIdle()
            val resumed = viewModel(sessions, SavedStateHandle(mapOf(WorkoutSessionNavigation.ARG_RESUME to true)))
            val again = handle(WorkoutSessionNavigation.ACTION_CANCEL)
            val requested = viewModel(sessions, again)
            advanceUntilIdle()
            val restored = viewModel(sessions, again.restored())
            advanceUntilIdle()

            assertClosed(resumed)
            assertEquals(CancelDialog.DISCARD, requested.uiState.value.cancelDialog)
            assertClosed(restored)
        }

    private fun assertClosed(vm: WorkoutSessionViewModel) {
        assertEquals(active, vm.uiState.value.session)
        assertNull(vm.uiState.value.finishSheet)
        assertNull(vm.uiState.value.cancelDialog)
    }

    private fun handle(action: String) =
        SavedStateHandle(
            mapOf(
                WorkoutSessionNavigation.ARG_RESUME to true,
                WorkoutSessionNavigation.ARG_ACTION to action,
                WorkoutSessionNavigation.ARG_SESSION_ID to active.clientId,
            ),
        )

    /** 저장 상태를 Bundle로 꺼냈다가 새 핸들로 되살린다. 내비게이션 항목이 프로세스 재생성 때 하는 일과 같다 */
    @SuppressLint("RestrictedApi")
    private fun SavedStateHandle.restored(): SavedStateHandle = SavedStateHandle.createHandle(savedStateProvider().saveState(), null)

    private fun TestScope.viewModel(
        sessions: FakeWorkoutSessionRepository,
        savedStateHandle: SavedStateHandle,
    ) = WorkoutSessionViewModel(
        sessionRepository = sessions,
        routineRepository = FakeRoutineRepository(mutableListOf()),
        catalogRepository = FakeExerciseCatalogRepository(exercises = emptyList()),
        scheduleRepository = FakeWorkoutScheduleRepository(),
        savedStateHandle = savedStateHandle,
        uploadScheduler = CountingUploadScheduler(mutableListOf()),
        restAlarm = RecordingRestAlarm(),
        clock = Clock.fixed(now, ZoneOffset.UTC),
    )

    private fun session(): WorkoutSession {
        val values = SetValues(BigDecimal("60"), 8, null)
        val exercise =
            SessionExercise(
                sortOrder = 1,
                originStartOrder = 1,
                exerciseId = 42,
                exerciseName = "바벨 벤치프레스",
                recordType = RecordType.WEIGHT_REPS,
                weightType = WeightType.EXTERNAL,
                restSeconds = 120,
                skipped = false,
                sets =
                    listOf(
                        SessionSet(1, 1, values, values, SetStatus.COMPLETED, now.minusSeconds(60)),
                        SessionSet(2, 2, values, null, SetStatus.PENDING, null),
                    ),
            )
        return WorkoutSession(
            clientId = "active",
            startedAt = now.minusSeconds(600),
            source = SessionSource(1, "상체 A"),
            startExercises = listOf(exercise.copy(originStartOrder = null)),
            performedExercises = listOf(exercise),
            position = SessionPosition(1, 2),
        )
    }
}
