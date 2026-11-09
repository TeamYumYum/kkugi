package com.nyamnyam.feature.coaching.ui.targetcalorie

import com.nyamnyam.feature.coaching.data.FakeTargetCalorieRepository
import com.nyamnyam.feature.coaching.data.FakeTargetCalorieRepository.Companion.TARGET
import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-500 T1~T6, T10, T11. ViewModel은 Hilt 없이 생성자로 만들고 Repository는 대역을 넘긴다(ADR-06). */
@OptIn(ExperimentalCoroutinesApi::class)
class TargetCalorieViewModelTest {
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
    fun loadShowsBasis() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository())
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(TargetCalorieStatus.LOADED, state.status)
            assertEquals(TARGET, state.target)
            assertEquals("1600", state.input)
            assertTrue(state.canEdit)
        }

    @Test
    fun targetInputOutOfRangeIsNotSent() =
        runTest {
            val repository = FakeTargetCalorieRepository()
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onInputChange("1279")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(TargetInputError.OUT_OF_RANGE, viewModel.uiState.value.inputError)
            assertTrue(repository.changed.isEmpty())
        }

    @Test
    fun inputKeepsDigitsOnlyAndClearsError() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository())
            advanceUntilIdle()
            viewModel.onInputChange("")
            viewModel.onSave()
            assertEquals(TargetInputError.EMPTY, viewModel.uiState.value.inputError)

            viewModel.onInputChange("1,7a00kcal")

            assertEquals("1700", viewModel.uiState.value.input)
            assertNull(viewModel.uiState.value.inputError)
        }

    @Test
    fun saveAnnouncesTomorrow() =
        runTest {
            val repository = FakeTargetCalorieRepository()
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onInputChange("1700")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(listOf(1700), repository.changed)
            assertEquals(
                1700,
                viewModel.uiState.value.target
                    ?.targetKcal,
            )
            assertTrue(
                viewModel.uiState.value.target
                    ?.manualTarget == true,
            )
            assertFalse(viewModel.uiState.value.isSaving)
            assertEquals(TargetCalorieEvent.Saved(1700), viewModel.events.first())
        }

    @Test
    fun serverOutOfRangeShowsRangeMessage() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository(change = { TargetChangeResult.OutOfRange }))
            advanceUntilIdle()

            viewModel.onInputChange("1700")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(TargetInputError.OUT_OF_RANGE, viewModel.uiState.value.inputError)
            assertEquals(
                1600,
                viewModel.uiState.value.target
                    ?.targetKcal,
            )
        }

    @Test
    fun networkErrorKeepsInput() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository(change = { TargetChangeResult.Network }))
            advanceUntilIdle()

            viewModel.onInputChange("1700")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals("1700", viewModel.uiState.value.input)
            assertEquals(TargetCalorieEvent.NetworkFailed, viewModel.events.first())
        }

    @Test
    fun loadFailureShowsRetry() =
        runTest {
            val repository = FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Network, TargetCalorieLoad.Loaded(TARGET)))
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()
            assertEquals(TargetCalorieStatus.LOAD_FAILED, viewModel.uiState.value.status)

            viewModel.onRetryLoad()
            advanceUntilIdle()

            assertEquals(TargetCalorieStatus.LOADED, viewModel.uiState.value.status)
        }

    @Test
    fun loginRequiredLeavesScreen() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.LoginRequired)))
            advanceUntilIdle()

            assertEquals(TargetCalorieExit.LOGIN, viewModel.uiState.value.exit)
        }

    @Test
    fun recalcReloadsPlan() =
        runTest {
            val recalculated = TARGET.copy(targetKcal = 1700)
            val repository =
                FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Loaded(TARGET), TargetCalorieLoad.Loaded(recalculated)))
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(1, repository.recalcCount)
            assertEquals(2, repository.loadCount)
            assertEquals(
                1700,
                viewModel.uiState.value.target
                    ?.targetKcal,
            )
            assertEquals("1700", viewModel.uiState.value.input)
            assertFalse(viewModel.uiState.value.isRecalculating)
            assertEquals(TargetCalorieEvent.Recalculated, viewModel.events.first())
        }

    @Test
    fun recalcUnavailableKeepsPlan() =
        runTest {
            val repository = FakeTargetCalorieRepository(recalc = RecalcResult.Unavailable)
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(1, repository.loadCount)
            assertEquals(TARGET, viewModel.uiState.value.target)
            assertEquals(TargetCalorieEvent.RecalcUnavailable, viewModel.events.first())
        }

    @Test
    fun recalcConflictReloadsAndTells() =
        runTest {
            val repository = FakeTargetCalorieRepository(recalc = RecalcResult.Conflict)
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(2, repository.loadCount)
            assertEquals(TargetCalorieEvent.RecalcConflict, viewModel.events.first())
        }

    @Test
    fun oldServerWithoutRangeCannotEdit() =
        runTest {
            val repository = FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Loaded(TARGET.copy(range = null, basis = null))))
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.canEdit)
            assertTrue(repository.changed.isEmpty())
        }

    // ---- 리뷰 반영 ----

    @Test
    fun saveUnchangedValueIsBlocked() =
        runTest {
            // 미리 채운 지금 목표를 그대로 저장하면 자동 목표가 직접 정한 목표로 바뀐다. 저장하지 않는다(U1)
            val repository = FakeTargetCalorieRepository()
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.canSave)
            viewModel.onSave()
            advanceUntilIdle()

            assertTrue(repository.changed.isEmpty())
        }

    @Test
    fun rangeBoundariesAreInclusive() =
        runTest {
            val repository = FakeTargetCalorieRepository(change = { TargetChangeResult.Saved(TARGET) })
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            for (value in listOf("1280", "1920", "1921")) {
                viewModel.onInputChange(value)
                viewModel.onSave()
                advanceUntilIdle()
            }

            assertEquals(listOf(1280, 1920), repository.changed)
            assertEquals(TargetInputError.OUT_OF_RANGE, viewModel.uiState.value.inputError)
        }

    @Test
    fun doubleTapSendsOnce() =
        runTest {
            val repository = FakeTargetCalorieRepository()
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onInputChange("1700")
            viewModel.onSave()
            viewModel.onSave()
            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(listOf(1700), repository.changed)
            assertEquals(0, repository.recalcCount)
        }

    @Test
    fun savedValueAppliesFromTomorrowUntilRecalc() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository())
            advanceUntilIdle()
            viewModel.onInputChange("1700")
            viewModel.onSave()
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.appliesFromTomorrow)

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.appliesFromTomorrow)
        }

    @Test
    fun recalcReloadFailureTells() =
        runTest {
            val repository = FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Loaded(TARGET), TargetCalorieLoad.Network))
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(TargetCalorieEvent.RecalculatedReloadFailed, viewModel.events.first())
        }

    @Test
    fun recalcFailureHasItsOwnMessage() =
        runTest {
            val viewModel = TargetCalorieViewModel(FakeTargetCalorieRepository(recalc = RecalcResult.Failure))
            advanceUntilIdle()

            viewModel.onRecalculate()
            advanceUntilIdle()

            assertEquals(TargetCalorieEvent.RecalcFailed, viewModel.events.first())
        }

    @Test
    fun serverOutOfRangeReloadsRangeAndKeepsInput() =
        runTest {
            val narrowed = TARGET.copy(range = 1300..1800)
            val repository =
                FakeTargetCalorieRepository(
                    loads = listOf(TargetCalorieLoad.Loaded(TARGET), TargetCalorieLoad.Loaded(narrowed)),
                    change = { TargetChangeResult.OutOfRange },
                )
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onInputChange("1900")
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(
                1300..1800,
                viewModel.uiState.value.target
                    ?.range,
            )
            assertEquals("1900", viewModel.uiState.value.input)
            assertEquals(TargetInputError.OUT_OF_RANGE, viewModel.uiState.value.inputError)
        }

    // ---- S15P31E101-577 재계산 대기 ----

    @Test
    fun dismissRecalcClearsPending() =
        runTest {
            val repository =
                FakeTargetCalorieRepository(
                    loads = listOf(TargetCalorieLoad.Loaded(TARGET.copy(recalcPending = true)), TargetCalorieLoad.Loaded(TARGET)),
                )
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()
            assertTrue(
                viewModel.uiState.value.target
                    ?.recalcPending == true,
            )

            viewModel.onDismissRecalc()
            advanceUntilIdle()

            assertEquals(1, repository.dismissCount)
            assertEquals(0, repository.recalcCount)
            assertFalse(
                viewModel.uiState.value.target
                    ?.recalcPending == true,
            )
            assertEquals(TargetCalorieEvent.RecalcDismissed, viewModel.events.first())
        }

    @Test
    fun dismissFailureTells() =
        runTest {
            val pending = TARGET.copy(recalcPending = true)
            val repository = FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Loaded(pending)), dismiss = RecalcResult.Network)
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onDismissRecalc()
            advanceUntilIdle()

            assertTrue(
                viewModel.uiState.value.target
                    ?.recalcPending == true,
            )
            assertFalse(viewModel.uiState.value.isRecalculating)
            assertEquals(TargetCalorieEvent.NetworkFailed, viewModel.events.first())
        }

    @Test
    fun dismissConflictReloads() =
        runTest {
            val pending = TARGET.copy(recalcPending = true)
            val changed = TARGET.copy(targetKcal = 1700)
            val repository =
                FakeTargetCalorieRepository(
                    loads = listOf(TargetCalorieLoad.Loaded(pending), TargetCalorieLoad.Loaded(changed)),
                    dismiss = RecalcResult.Conflict,
                )
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onDismissRecalc()
            advanceUntilIdle()

            assertEquals(
                1700,
                viewModel.uiState.value.target
                    ?.targetKcal,
            )
            assertEquals(TargetCalorieEvent.RecalcConflict, viewModel.events.first())
        }

    @Test
    fun dismissedButReloadFailedHidesPrompt() =
        runTest {
            val pending = TARGET.copy(recalcPending = true)
            val repository = FakeTargetCalorieRepository(loads = listOf(TargetCalorieLoad.Loaded(pending), TargetCalorieLoad.Network))
            val viewModel = TargetCalorieViewModel(repository)
            advanceUntilIdle()

            viewModel.onDismissRecalc()
            advanceUntilIdle()

            assertFalse(
                viewModel.uiState.value.target
                    ?.recalcPending == true,
            )
            assertEquals(TargetCalorieEvent.RecalcDismissed, viewModel.events.first())
        }
}
