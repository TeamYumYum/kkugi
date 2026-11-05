package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository
import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository.Companion.WEEK
import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import kotlinx.coroutines.CompletableDeferred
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-461 T1-T4. ViewModel은 Hilt 없이 생성자로 만들고 Fake Repository를 넘긴다(ADR-06) */
@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReportViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** T1 */
    @Test
    fun loadsByWeek() =
        runTest {
            val repository = FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()))
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open("2026-11-09")
            advanceUntilIdle()

            assertEquals(listOf(WEEK), repository.requestedWeeks)
            val content = (viewModel.uiState.value as WeeklyReportUiState.Loaded).report
            assertEquals(WEEK, content.periodStartDate)
            assertEquals(WEEK.plusDays(6), content.periodEndDate)
            assertTrue(content.diet is ReportSection.Shown)
            assertTrue(content.nutrients is ReportSection.Shown)
            assertTrue(content.workout is ReportSection.Shown)
            assertTrue(content.weight is ReportSection.Shown)
            assertEquals("이번 주에도 식단을 꾸준히 기록했어요.", content.comment)
        }

    /** T2 */
    @Test
    fun nullSections_showNoRecord() =
        runTest {
            val report =
                FakeWeeklyReportRepository.report().let {
                    it.copy(
                        diet =
                            it.diet.copy(
                                loggedDays = 0,
                                achievedDays = 0,
                                avgIntakeKcal = null,
                                avgTargetKcal = null,
                                level = DietLevel.NO_RECORD,
                            ),
                        nutrients = it.nutrients.copy(carbRate = null, proteinRate = null, fatRate = null, weakest = null),
                        workout = WeeklyReportWorkout(null, null, WorkoutLevel.NO_GOAL),
                        weight = WeeklyReportWeight(null, null, null, WeightTrend.NO_RECORD),
                    )
                }
            val viewModel = WeeklyReportViewModel(FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.Loaded(report)))

            viewModel.open("2026-11-09")
            advanceUntilIdle()

            val content = (viewModel.uiState.value as WeeklyReportUiState.Loaded).report
            assertEquals(ReportSection.NoRecord, content.diet)
            assertEquals(ReportSection.NoRecord, content.nutrients)
            assertEquals(ReportSection.NoRecord, content.workout)
            assertEquals(ReportSection.NoRecord, content.weight)
        }

    /** T3 */
    @Test
    fun notFound_and_error() =
        runTest {
            val repository = FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.NotFound)
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open("2026-11-09")
            advanceUntilIdle()
            assertEquals(WeeklyReportUiState.Empty, viewModel.uiState.value)

            val failing = FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.Failed)
            val retrying = WeeklyReportViewModel(failing)
            retrying.open("2026-11-09")
            advanceUntilIdle()
            assertEquals(WeeklyReportUiState.Error, retrying.uiState.value)

            // 다시 시도하면 같은 주를 다시 부른다
            failing.weekResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report())
            retrying.onRetry()
            advanceUntilIdle()
            assertTrue(retrying.uiState.value is WeeklyReportUiState.Loaded)
            assertEquals(listOf(WEEK, WEEK), failing.requestedWeeks)

            // 잘못된 날짜는 부르지 않고 빈 상태다
            val invalid = FakeWeeklyReportRepository()
            val invalidViewModel = WeeklyReportViewModel(invalid)
            invalidViewModel.open("2026-13-40")
            advanceUntilIdle()
            assertEquals(WeeklyReportUiState.Empty, invalidViewModel.uiState.value)
            assertTrue(invalid.requestedWeeks.isEmpty())
        }

    /** T4 */
    @Test
    fun opening_remembersWeek() =
        runTest {
            val repository = FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()))
            val viewModel = WeeklyReportViewModel(repository)
            assertNull(repository.lastOpened)

            viewModel.open("2026-11-09")
            advanceUntilIdle()

            assertEquals(WEEK, repository.lastOpened)
        }

    /** T23. 체중 변화가 건강 목표에 맞을 때만 체중 칩을 성공 색으로 칠한다. 목표를 읽지 못하면 중립이다 */
    @Test
    fun weightOnTrack_followsHealthGoal() =
        runTest {
            suspend fun onTrack(goal: HealthGoal?): Boolean {
                val repository =
                    FakeWeeklyReportRepository(weekResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()), goal = goal)
                val viewModel = WeeklyReportViewModel(repository)
                viewModel.open("2026-11-09")
                advanceUntilIdle()
                return (viewModel.uiState.value as WeeklyReportUiState.Loaded).report.weightOnTrack
            }

            // 예시 리포트의 체중은 DOWN이다
            assertTrue(onTrack(HealthGoal.LOSE))
            assertFalse(onTrack(HealthGoal.GAIN))
            assertFalse(onTrack(HealthGoal.MAINTAIN))
            assertFalse(onTrack(null))
            assertTrue(weightOnTrack(WeightTrend.UP, HealthGoal.GAIN))
            assertTrue(weightOnTrack(WeightTrend.FLAT, HealthGoal.MAINTAIN))
            assertFalse(weightOnTrack(WeightTrend.NO_RECORD, HealthGoal.LOSE))
        }

    /** T27. 건강 목표가 늦게 와도 리포트를 먼저 보이고, 목표가 오면 체중 칩 색만 바꾼다(리뷰 X5) */
    @Test
    fun slowHealthGoal_showsReportFirst() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val repository =
                FakeWeeklyReportRepository(
                    weekResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()),
                    goal = HealthGoal.LOSE,
                )
            repository.goalGate = gate
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open("2026-11-09")
            advanceUntilIdle()
            val first = viewModel.uiState.value as WeeklyReportUiState.Loaded
            assertFalse(first.report.weightOnTrack)

            gate.complete(Unit)
            advanceUntilIdle()
            assertTrue((viewModel.uiState.value as WeeklyReportUiState.Loaded).report.weightOnTrack)
        }
}
