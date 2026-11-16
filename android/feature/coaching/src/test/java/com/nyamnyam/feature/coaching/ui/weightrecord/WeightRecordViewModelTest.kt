package com.nyamnyam.feature.coaching.ui.weightrecord

import com.nyamnyam.feature.coaching.data.FakeWeightRecordRepository
import com.nyamnyam.feature.coaching.data.FakeWeightRecordRepository.Companion.TODAY
import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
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
import java.math.BigDecimal

/**
 * 플랜 T4~T14. ViewModel 단위 테스트는 Hilt 없이 생성자로 만든다(ADR-06). Repository는 테스트 소스의 Fake 구현을 넘긴다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WeightRecordViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    private val yesterday = WeightRecord(TODAY.minusDays(1), BigDecimal("68.0"))
    private val today = WeightRecord(TODAY, BigDecimal("67.6"))

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun loadsRecentRecords() =
        runTest {
            val older = WeightRecord(TODAY.minusDays(3), BigDecimal("67.9"))
            val viewModel =
                WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(older, today, yesterday)))
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(WeightRecordStatus.LOADED, state.status)
            // Fake가 준 순서 그대로 둔다. 정렬은 Repository 구현이 맡는다
            assertEquals(listOf(older, today, yesterday), state.records)
            assertEquals(today, state.todayRecord)
        }

    @Test
    fun emptyAndError() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val viewModel = WeightRecordViewModel(FakeWeightRecordRepository(gate = gate))
            advanceUntilIdle()
            assertEquals(WeightRecordStatus.LOADING, viewModel.uiState.value.status)

            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(WeightRecordStatus.LOADED, viewModel.uiState.value.status)
            assertTrue(
                viewModel.uiState.value.records
                    .isEmpty(),
            )

            val failed = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = WeightRecordsLoad.Failure))
            advanceUntilIdle()
            assertEquals(WeightRecordStatus.LOAD_FAILED, failed.uiState.value.status)
            assertNull(failed.uiState.value.value)
            assertFalse(failed.uiState.value.canSave)
        }

    @Test
    fun startValuePriority() =
        runTest {
            val withToday =
                WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today, yesterday)))
            advanceUntilIdle()
            assertEquals(BigDecimal("67.6"), withToday.uiState.value.value)

            val latestOnly = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(yesterday)))
            advanceUntilIdle()
            assertEquals(BigDecimal("68.0"), latestOnly.uiState.value.value)

            val profileOnly =
                WeightRecordViewModel(
                    FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(fallback = BigDecimal("61.4"))),
                )
            advanceUntilIdle()
            assertEquals(BigDecimal("61.4"), profileOnly.uiState.value.value)
        }

    @Test
    fun todayRecordShowsReplaceNotice() =
        runTest {
            val withToday = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today)))
            advanceUntilIdle()
            assertEquals(today, withToday.uiState.value.todayRecord)

            val without = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(yesterday)))
            advanceUntilIdle()
            assertNull(without.uiState.value.todayRecord)
        }

    /** 604 T11. 기간을 고르면 그래프에 쓸 기록만 바뀐다. 서버를 다시 부르지 않는다 */
    @Test
    fun selectPeriodFiltersChartRecords() =
        runTest(dispatcher) {
            val old = WeightRecord(TODAY.minusDays(100), BigDecimal("70.0"))
            val repository = FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today, yesterday, old))
            val viewModel = WeightRecordViewModel(repository)
            advanceUntilIdle()

            assertEquals(listOf(yesterday, today), viewModel.uiState.value.chartRecords)
            viewModel.onSelectPeriod(WeightPeriod.MONTH_6)

            assertEquals(WeightPeriod.MONTH_6, viewModel.uiState.value.period)
            assertEquals(listOf(old, yesterday, today), viewModel.uiState.value.chartRecords)
        }

    @Test
    fun stepChangesValue() =
        runTest {
            val viewModel = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today)))
            advanceUntilIdle()

            viewModel.onIncrease()
            assertEquals(BigDecimal("67.7"), viewModel.uiState.value.value)
            viewModel.onDecrease()
            viewModel.onDecrease()
            assertEquals(BigDecimal("67.5"), viewModel.uiState.value.value)
        }

    @Test
    fun typeThenCommit() =
        runTest {
            val viewModel = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today)))
            advanceUntilIdle()

            viewModel.onStartEditing()
            assertEquals(WeightEditing(text = "67.6"), viewModel.uiState.value.editing)

            viewModel.onEditingChange("7a0.2")
            assertEquals(
                "70.2",
                viewModel.uiState.value.editing
                    ?.text,
            )
            assertTrue(viewModel.onCommitEditing())
            assertEquals(BigDecimal("70.2"), viewModel.uiState.value.value)
            assertNull(viewModel.uiState.value.editing)

            // 규칙을 통과하지 못하면 입력은 그대로 두고 오류만 보인다
            viewModel.onStartEditing()
            viewModel.onEditingChange("19")
            assertFalse(viewModel.onCommitEditing())
            assertEquals(WeightEditing(text = "19", error = WeightError.OUT_OF_RANGE), viewModel.uiState.value.editing)
            assertEquals(BigDecimal("70.2"), viewModel.uiState.value.value)
        }

    @Test
    fun extraDecimalBlocksCommitAndSaveUntilCorrected() =
        runTest {
            val repository = FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today))
            val viewModel = WeightRecordViewModel(repository)
            advanceUntilIdle()

            viewModel.onStartEditing()
            viewModel.onEditingChange("70.55")
            assertFalse(viewModel.onCommitEditing())
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(WeightEditing("70.55", WeightError.TOO_MANY_DECIMALS), viewModel.uiState.value.editing)
            assertEquals(BigDecimal("67.6"), viewModel.uiState.value.value)
            assertTrue(repository.savedValues.isEmpty())

            viewModel.onEditingChange("70.5")
            assertNull(
                viewModel.uiState.value.editing
                    ?.error,
            )
            viewModel.onSave()
            advanceUntilIdle()
            assertEquals(listOf(BigDecimal("70.5")), repository.savedValues)
        }

    @Test
    fun saveCreatedUpdatesListAndNotice() =
        runTest {
            val repository = FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(yesterday))
            val viewModel = WeightRecordViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onIncrease()
            viewModel.onSave()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf(BigDecimal("68.1")), repository.savedValues)
            assertEquals(WeightRecord(TODAY, BigDecimal("68.1")), state.todayRecord)
            assertEquals(listOf(WeightRecord(TODAY, BigDecimal("68.1")), yesterday), state.records)
            assertFalse(state.isSaving)
            assertEquals(listOf<WeightRecordEvent>(WeightRecordEvent.Saved(created = true)), events)
        }

    @Test
    fun saveReplaced() =
        runTest {
            val replaced = WeightRecord(TODAY, BigDecimal("67.8"))
            val repository =
                FakeWeightRecordRepository(
                    loadResult = FakeWeightRecordRepository.loaded(today, yesterday),
                    saveResult = WeightSaveResult.Saved(replaced, created = false),
                )
            val viewModel = WeightRecordViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(listOf(replaced, yesterday), viewModel.uiState.value.records)
            assertEquals(listOf<WeightRecordEvent>(WeightRecordEvent.Saved(created = false)), events)
        }

    @Test
    fun savingWhileEditingCommitsFirst() =
        runTest {
            val repository = FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today))
            val viewModel = WeightRecordViewModel(repository)
            advanceUntilIdle()

            viewModel.onStartEditing()
            viewModel.onEditingChange("19")
            viewModel.onSave()
            advanceUntilIdle()
            assertTrue(repository.savedValues.isEmpty())

            viewModel.onEditingChange("72")
            viewModel.onSave()
            advanceUntilIdle()
            assertEquals(listOf(BigDecimal("72")), repository.savedValues)
        }

    @Test
    fun serverRejectionShownUnderPicker() =
        runTest {
            val repository =
                FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today), saveResult = WeightSaveResult.OutOfRange)
            val viewModel = WeightRecordViewModel(repository)
            advanceUntilIdle()

            viewModel.onSave()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(WeightSaveError.OUT_OF_RANGE, state.saveError)
            assertFalse(state.isSaving)
            assertEquals(BigDecimal("67.6"), state.value)

            // 값을 바꾸면 안내가 사라진다
            viewModel.onIncrease()
            assertNull(viewModel.uiState.value.saveError)

            val invalid =
                FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today), saveResult = WeightSaveResult.Invalid)
            val invalidViewModel = WeightRecordViewModel(invalid)
            advanceUntilIdle()
            invalidViewModel.onSave()
            advanceUntilIdle()
            assertEquals(WeightSaveError.INVALID, invalidViewModel.uiState.value.saveError)

            val future =
                FakeWeightRecordRepository(
                    loadResult = FakeWeightRecordRepository.loaded(today),
                    saveResult = WeightSaveResult.DateInFuture,
                )
            val futureViewModel = WeightRecordViewModel(future)
            advanceUntilIdle()
            futureViewModel.onSave()
            advanceUntilIdle()
            assertEquals(WeightSaveError.DATE_IN_FUTURE, futureViewModel.uiState.value.saveError)
        }

    @Test
    fun networkFailureKeepsValue() =
        runTest {
            val repository =
                FakeWeightRecordRepository(loadResult = FakeWeightRecordRepository.loaded(today), saveResult = WeightSaveResult.Network)
            val viewModel = WeightRecordViewModel(repository)
            val events = collectEvents(viewModel)
            advanceUntilIdle()

            viewModel.onIncrease()
            viewModel.onSave()
            advanceUntilIdle()

            assertEquals(BigDecimal("67.7"), viewModel.uiState.value.value)
            assertEquals(listOf<WeightRecordEvent>(WeightRecordEvent.SaveNetworkFailed), events)
        }

    @Test
    fun loginAndOnboardingRequired() =
        runTest {
            val login = WeightRecordViewModel(FakeWeightRecordRepository(loadResult = WeightRecordsLoad.LoginRequired))
            advanceUntilIdle()
            assertEquals(WeightRecordExit.LOGIN, login.uiState.value.exit)

            val onboarding =
                WeightRecordViewModel(
                    FakeWeightRecordRepository(
                        loadResult = FakeWeightRecordRepository.loaded(today),
                        saveResult = WeightSaveResult.OnboardingRequired,
                    ),
                )
            advanceUntilIdle()
            onboarding.onSave()
            advanceUntilIdle()
            assertEquals(WeightRecordExit.ONBOARDING, onboarding.uiState.value.exit)
            assertFalse(onboarding.uiState.value.canSave)
        }

    private fun TestScope.collectEvents(viewModel: WeightRecordViewModel): List<WeightRecordEvent> {
        val events = mutableListOf<WeightRecordEvent>()
        // 모으는 코루틴을 바로 시작해 둔다. 기본 디스패처로 띄우면 이벤트가 나간 뒤에야 구독이 시작될 수 있다(마이 화면 테스트와 같다)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.events.collect { events += it } }
        return events
    }
}
