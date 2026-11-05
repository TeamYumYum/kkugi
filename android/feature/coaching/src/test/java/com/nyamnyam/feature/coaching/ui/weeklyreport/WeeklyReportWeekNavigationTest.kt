package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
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
import java.time.LocalDate

/** 플랜 S15P31E101-525 T4-T8. 최근 4주 미리 읽기와 이전·다음 이동 */
@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReportWeekNavigationTest {
    private val dispatcher = StandardTestDispatcher()

    private val latest = LocalDate.of(2026, 11, 9)
    private val week2 = latest.minusWeeks(1)
    private val week3 = latest.minusWeeks(2)
    private val week4 = latest.minusWeeks(3)

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** 최신 11/9, 11/2 있음, 10/26 없음, 10/19 있음 */
    private fun repository() =
        FakeWeeklyReportRepository(latestResult = loaded(latest)).apply {
            weekResults[latest] = loaded(latest)
            weekResults[week2] = loaded(week2)
            weekResults[week3] = WeeklyReportLoad.NotFound
            weekResults[week4] = loaded(week4)
        }

    private fun loaded(week: LocalDate) = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report(week))

    private fun shownWeek(viewModel: WeeklyReportViewModel) = (viewModel.uiState.value as WeeklyReportUiState.Loaded).report.weekStartDate

    /** T4 */
    @Test
    fun weekWindow_skipsMissingWeeks() =
        runTest {
            val viewModel = WeeklyReportViewModel(repository())

            viewModel.open(latest.toString())
            advanceUntilIdle()
            assertEquals(WeekNavigation(latest, previous = week2, next = null), viewModel.navigation.value)

            viewModel.onPrevious()
            advanceUntilIdle()
            assertEquals(WeekNavigation(week2, previous = week4, next = latest), viewModel.navigation.value)

            // 10/26은 리포트가 없어 건너뛴다
            viewModel.onPrevious()
            advanceUntilIdle()
            assertEquals(week4, shownWeek(viewModel))
            assertEquals(WeekNavigation(week4, previous = null, next = week2), viewModel.navigation.value)

            // 더 이전은 없다
            viewModel.onPrevious()
            advanceUntilIdle()
            assertEquals(week4, shownWeek(viewModel))
        }

    /** T5 */
    @Test
    fun navigationUsesPrefetched() =
        runTest {
            val repository = repository()
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open(latest.toString())
            advanceUntilIdle()
            val requestedBefore = repository.requestedWeeks.toList()

            viewModel.onPrevious()
            advanceUntilIdle()

            assertEquals(week2, shownWeek(viewModel))
            assertEquals(requestedBefore, repository.requestedWeeks)
        }

    /** T6 */
    @Test
    fun prefetchDoesNotRemember() =
        runTest {
            val repository = repository()
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open(latest.toString())
            advanceUntilIdle()
            assertEquals(latest, repository.lastOpened)

            // 이전 주로 가도 더 늦은 기억을 덮어쓰지 않는다(461 리뷰 W1)
            viewModel.onPrevious()
            advanceUntilIdle()
            assertEquals(latest, repository.lastOpened)
        }

    /** T6 보조: 미리 읽은 주는 기억하지 않는다. 지난 주를 먼저 열면 그 주만 기억한다 */
    @Test
    fun prefetchedLatestIsNotRemembered() =
        runTest {
            val repository = repository()
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open(week4.toString())
            advanceUntilIdle()

            assertEquals(week4, repository.lastOpened)
        }

    /** T7 */
    @Test
    fun oldWeekOutsideWindow() =
        runTest {
            val old = latest.minusWeeks(5)
            val repository = repository().apply { weekResults[old] = loaded(old) }
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open(old.toString())
            advanceUntilIdle()

            assertEquals(old, shownWeek(viewModel))
            assertEquals(WeekNavigation(old, previous = null, next = week4), viewModel.navigation.value)
        }

    /** T8 */
    @Test
    fun failedPrefetch_showsErrorOnNavigate() =
        runTest {
            val repository = repository().apply { weekResults[week2] = WeeklyReportLoad.Failed }
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open(latest.toString())
            advanceUntilIdle()
            assertEquals(week2, viewModel.navigation.value?.previous)

            viewModel.onPrevious()
            advanceUntilIdle()
            assertEquals(WeeklyReportUiState.Error, viewModel.uiState.value)

            repository.weekResults[week2] = loaded(week2)
            viewModel.onRetry()
            advanceUntilIdle()
            assertEquals(week2, shownWeek(viewModel))
        }

    /** 최신 리포트가 없으면 미리 읽지 않고 화살표도 없다 */
    @Test
    fun noLatest_noArrows() =
        runTest {
            val repository = FakeWeeklyReportRepository(weekResult = loaded(latest))
            val viewModel = WeeklyReportViewModel(repository)

            viewModel.open(latest.toString())
            advanceUntilIdle()

            val navigation = viewModel.navigation.value
            assertNull(navigation?.previous)
            assertNull(navigation?.next)
            assertEquals(listOf(latest), repository.requestedWeeks)
        }

    /** 리뷰 F1: 화면이 다시 만들어져 같은 경로 인자로 다시 열어도 이동한 주와 화살표를 지킨다 */
    @Test
    fun reopenSameArgument_keepsNavigatedWeek() =
        runTest {
            val repository = repository()
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open(latest.toString())
            advanceUntilIdle()
            viewModel.onPrevious()
            advanceUntilIdle()
            val requestedBefore = repository.requestedWeeks.toList()

            viewModel.open(latest.toString())
            advanceUntilIdle()

            assertEquals(week2, shownWeek(viewModel))
            assertEquals(WeekNavigation(week2, previous = week4, next = latest), viewModel.navigation.value)
            assertEquals(requestedBefore, repository.requestedWeeks)
        }

    /** 리뷰 F2: 처음에 최신 리포트를 못 읽었으면 다시 시도할 때 미리 읽기도 다시 해 화살표가 생긴다 */
    @Test
    fun retryAfterFailedLatest_restoresArrows() =
        runTest {
            val repository = repository().apply { latestResult = WeeklyReportLoad.Failed }
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open(latest.toString())
            advanceUntilIdle()
            assertNull(viewModel.navigation.value?.previous)

            repository.latestResult = loaded(latest)
            viewModel.onRetry()
            advanceUntilIdle()

            assertEquals(WeekNavigation(latest, previous = week2, next = null), viewModel.navigation.value)
        }

    /** 리뷰 F3(D7): 한 번 읽은 건강 목표를 미리 읽은 주에도 써서 체중 칩 색을 정한다 */
    @Test
    fun healthGoalAppliesToPrefetchedWeek() =
        runTest {
            val repository = repository().apply { goal = HealthGoal.LOSE }
            val viewModel = WeeklyReportViewModel(repository)
            viewModel.open(latest.toString())
            advanceUntilIdle()

            viewModel.onPrevious()
            advanceUntilIdle()

            val shown = viewModel.uiState.value as WeeklyReportUiState.Loaded
            assertEquals(week2, shown.report.weekStartDate)
            // 예시 리포트의 체중은 DOWN이라 감량 목표에 맞다
            assertTrue(shown.report.weightOnTrack)
        }
}
