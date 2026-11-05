package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.DefaultWeeklyReportRepositoryTest
import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository
import com.nyamnyam.feature.coaching.data.FakeWeeklyReportRepository.Companion.WEEK
import com.nyamnyam.feature.coaching.data.InMemoryWeeklyReportSeenStore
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
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-461 T7·T8. 최신 리포트가 마지막으로 연 주보다 새로울 때만 카드를 보인다(설계 결정 D8) */
@OptIn(ExperimentalCoroutinesApi::class)
class WeeklyReportCardViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** T7 */
    @Test
    fun shownWhenNewer() =
        runTest {
            val repository =
                FakeWeeklyReportRepository(
                    latestResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()),
                    lastOpened = WEEK.minusWeeks(1),
                )
            val viewModel = WeeklyReportCardViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(WeeklyReportCardState.Visible(WEEK), viewModel.state.value)

            // 연 적이 없어도 보인다
            val never =
                WeeklyReportCardViewModel(
                    FakeWeeklyReportRepository(latestResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report())),
                )
            never.refresh()
            advanceUntilIdle()
            assertEquals(WeeklyReportCardState.Visible(WEEK), never.state.value)
        }

    /** 525 T1(461 T8 기대값 변경). 최신 리포트를 이미 봤으면 작은 진입 줄을 보인다 */
    @Test
    fun seenLatest_showsEntry() =
        runTest {
            val seen =
                WeeklyReportCardViewModel(
                    FakeWeeklyReportRepository(
                        latestResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()),
                        lastOpened = WEEK,
                    ),
                )
            seen.refresh()
            advanceUntilIdle()

            assertEquals(WeeklyReportCardState.Entry(WEEK), seen.state.value)
        }

    /** 525 T2(461 T8). 리포트가 없거나 조회에 실패하면 아무것도 보이지 않는다 */
    @Test
    fun hiddenWhenMissingOrFailed() =
        runTest {
            val missing = WeeklyReportCardViewModel(FakeWeeklyReportRepository(latestResult = WeeklyReportLoad.NotFound))
            val failed = WeeklyReportCardViewModel(FakeWeeklyReportRepository(latestResult = WeeklyReportLoad.Failed))
            listOf(missing, failed).forEach { it.refresh() }
            advanceUntilIdle()

            assertEquals(WeeklyReportCardState.Hidden, missing.state.value)
            assertEquals(WeeklyReportCardState.Hidden, failed.state.value)
        }

    /**
     * T18(리뷰 W1 재현). 최신 리포트를 연 뒤 지난 알림으로 이전 리포트를 열어도, 성장 탭 카드가 다시 나타나지 않는다.
     * 실제 저장소 조립([DefaultWeeklyReportRepository])과 두 ViewModel을 그대로 쓴다
     */
    @Test
    fun openingOlderReportAfterLatest_keepsLatestEntry() =
        runTest {
            val latest = WEEK.plusWeeks(1)
            val repository = DefaultWeeklyReportRepositoryTest.repositoryWith(InMemoryWeeklyReportSeenStore(), latestWeek = latest)
            val card = WeeklyReportCardViewModel(repository)

            WeeklyReportViewModel(repository).open(latest.toString())
            advanceUntilIdle()
            card.refresh()
            advanceUntilIdle()
            // 525 기대값 변경: 숨김 대신 최신 리포트로 가는 작은 진입 줄
            assertEquals(WeeklyReportCardState.Entry(latest), card.state.value)

            // 지난주 알림을 눌러 이전 리포트를 연다
            WeeklyReportViewModel(repository).open(WEEK.toString())
            advanceUntilIdle()
            card.refresh()
            advanceUntilIdle()

            // 도착 카드로 되돌아가지 않는다(리뷰 W1). 진입 줄은 여전히 최신 리포트를 가리킨다
            assertEquals(WeeklyReportCardState.Entry(latest), card.state.value)
        }

    /** 리포트를 열고 돌아와 다시 확인하면 도착 카드가 작은 진입 줄로 바뀐다(525 기대값 변경) */
    @Test
    fun becomesEntryAfterOpeningAndRefreshing() =
        runTest {
            val repository = FakeWeeklyReportRepository(latestResult = WeeklyReportLoad.Loaded(FakeWeeklyReportRepository.report()))
            val viewModel = WeeklyReportCardViewModel(repository)
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(WeeklyReportCardState.Visible(WEEK), viewModel.state.value)

            repository.rememberOpened(WEEK)
            viewModel.refresh()
            advanceUntilIdle()
            assertEquals(WeeklyReportCardState.Entry(WEEK), viewModel.state.value)
        }
}
