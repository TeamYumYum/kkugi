package com.nyamnyam.feature.workout.ui.routinelist

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.workout.data.FakeRoutineRepository
import com.nyamnyam.feature.workout.data.model.Routine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-114의 T13-T15. 목록은 사본을 먼저 보이고 수동 새로고침만 서버를 부른다 */
@OptIn(ExperimentalCoroutinesApi::class)
class RoutineListViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun listEntryShowsCopyWithoutAutoRefresh() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(5), routine(3)))
            val gate = CompletableDeferred<Unit>()
            repository.beforeRefresh = { gate.await() }

            val viewModel = RoutineListViewModel(repository)
            advanceUntilIdle()

            assertEquals(
                listOf(3L, 5L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertFalse(viewModel.uiState.value.isLoading)
            assertEquals(0, repository.refreshCount)
        }

    @Test
    fun manualRefreshFailureKeepsListAndShowsNotice() =
        runTest {
            val cases =
                listOf(
                    ApiException(status = null, code = ApiException.NETWORK) to RoutineListNotice.CONNECTION,
                    ApiException(status = 500, code = ApiException.UNKNOWN) to RoutineListNotice.REFRESH_FAILED,
                    IllegalStateException("저장 실패") to RoutineListNotice.REFRESH_FAILED,
                )
            for ((failure, expected) in cases) {
                val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)), refreshError = failure)
                val gate = CompletableDeferred<Unit>()
                repository.beforeRefresh = { gate.await() }
                val viewModel = RoutineListViewModel(repository)
                advanceUntilIdle()

                viewModel.onRefresh()
                viewModel.onRefresh()
                runCurrent()
                assertTrue(viewModel.uiState.value.isRefreshing)
                gate.complete(Unit)
                advanceUntilIdle()

                assertEquals(expected.name, 1, repository.refreshCount)
                assertEquals(expected, viewModel.uiState.value.notice)
                assertEquals(
                    listOf(3L),
                    viewModel.uiState.value.routines
                        .map { it.id },
                )
                assertFalse(viewModel.uiState.value.isRefreshing)
            }
        }

    @Test
    fun manualRefreshSuccessReplacesList() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            repository.refreshedRoutines = listOf(routine(8), routine(5))
            val viewModel = RoutineListViewModel(repository)
            advanceUntilIdle()

            viewModel.onRefresh()
            advanceUntilIdle()

            assertEquals(
                listOf(5L, 8L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertNull(viewModel.uiState.value.notice)
            assertEquals(1, repository.refreshCount)
        }

    @Test
    fun resumeReloadsCopyAfterEditing() =
        runTest {
            val repository = FakeRoutineRepository(routines = mutableListOf(routine(3)))
            val viewModel = RoutineListViewModel(repository)
            advanceUntilIdle()
            repository.routines += routine(4)

            viewModel.onResume()
            advanceUntilIdle()

            assertEquals(
                listOf(3L, 4L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            assertEquals(0, repository.refreshCount)
        }

    /** 리뷰 E: 편집 화면이 계약 404로 돌아오면 목록이 "이미 삭제된 루틴" 안내를 보인다 */
    @Test
    fun goneNoticeShowsAfterEditorLeft() =
        runTest {
            val viewModel = RoutineListViewModel(FakeRoutineRepository(routines = mutableListOf(routine(3))))
            advanceUntilIdle()

            viewModel.onRoutineGone()
            advanceUntilIdle()

            assertEquals(RoutineListNotice.GONE, viewModel.uiState.value.notice)
            assertEquals(
                listOf(3L),
                viewModel.uiState.value.routines
                    .map { it.id },
            )
            viewModel.onNoticeDismissed()
            assertNull(viewModel.uiState.value.notice)
        }

    private fun routine(id: Long) = Routine(id = id, name = "루틴$id", exercises = emptyList())
}
