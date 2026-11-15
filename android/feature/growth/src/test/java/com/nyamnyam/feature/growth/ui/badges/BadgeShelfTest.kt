package com.nyamnyam.feature.growth.ui.badges

import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.FakeGrowthRepository
import com.nyamnyam.feature.growth.data.GrowthRepository
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.time.LocalDate

/** 마이 화면의 배지 선반(S15P31E101-624 D6). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BadgeShelfTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun badge(
        code: String,
        category: String,
        earnedOn: LocalDate? = null,
    ) = BadgeItem(code = code, name = code, earnedOn = earnedOn, remaining = null, top = false, category = category)

    /** 받은 배지를 최근 순으로 먼저 놓고, 남는 칸은 묶음마다 다음에 받을 배지부터 채운다 */
    @Test
    fun shelfPicksEarnedThenNext() {
        val badges =
            listOf(
                badge("D1", "DIET", LocalDate.of(2026, 10, 1)),
                badge("D3", "DIET", LocalDate.of(2026, 10, 3)),
                badge("D7", "DIET"),
                badge("D30", "DIET"),
                badge("W1", "WORKOUT"),
                badge("W4", "WORKOUT"),
            )

        assertEquals(listOf("D3", "D1", "D7", "W1", "D30"), badges.shelf().map { it.code })
    }

    @Test
    fun shelfIsShorterWhenFewBadges() {
        assertEquals(listOf("D1"), listOf(badge("D1", "DIET")).shelf().map { it.code })
        assertTrue(emptyList<BadgeItem>().shelf().isEmpty())
    }

    @Test
    fun opensCollectionAndShowsEarnedCount() {
        var opened = 0
        val badges = listOf(badge("D1", "DIET", LocalDate.of(2026, 10, 1)), badge("D3", "DIET"))
        composeRule.setContent { GTheme { BadgeShelf(BadgeShelfUiState(badges), { opened++ }) } }

        composeRule.onNodeWithText("배지 1개 받았어요").assertIsDisplayed().performClick()
        assertEquals(1, opened)
        composeRule.onNodeWithContentDescription("모을 수 있는 배지 2개").assertExists()
        composeRule.onNodeWithText("1/2").assertIsDisplayed()
        composeRule.onNodeWithText("+", substring = true).assertDoesNotExist()
    }

    /** 한 줄에 다 놓지 못하면 네 개만 놓고 남은 수를 쓴다. 메달 다섯 개만 보이면 전체가 다섯 개로 읽혔다(D9) */
    @Test
    fun overflowShowsRemainingCount() {
        val badges = (1..10).map { badge("D$it", "DIET", if (it == 1) LocalDate.of(2026, 10, 1) else null) }
        composeRule.setContent { GTheme { BadgeShelf(BadgeShelfUiState(badges), {}) } }

        composeRule.onNodeWithText("1/10").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("모을 수 있는 배지 10개").assertExists()
        // 화면에 실제로 그려진 남은 수를 본다(리뷰 F5)
        composeRule.onNodeWithText("+6").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("그 밖에 6개").assertExists()
    }

    /** 꽂힌 화면이 잠겨 있으면 선반도 눌리지 않는다(리뷰 F2) */
    @Test
    fun disabledShelfDoesNotOpen() {
        var opened = 0
        val badges = listOf(badge("D1", "DIET", LocalDate.of(2026, 10, 1)))
        composeRule.setContent { GTheme { BadgeShelf(BadgeShelfUiState(badges), { opened++ }, enabled = false) } }

        composeRule.onNodeWithText("배지 1개 받았어요").assertHasNoClickAction()
        assertEquals(0, opened)
    }

    /** 배지를 읽지 못했어도 제목 줄로 배지 모음에 갈 수 있다 */
    @Test
    fun emptyShelfStillOpensCollection() {
        var opened = 0
        composeRule.setContent { GTheme { BadgeShelf(BadgeShelfUiState(), { opened++ }) } }

        composeRule.onNodeWithText("배지 모음").assertIsDisplayed().performClick()
        assertEquals(1, opened)
    }

    @Test
    fun viewModelLoadsBadgesOnRefresh() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val viewModel = BadgeShelfViewModel(FakeGrowthRepository())
                val initial = viewModel.uiState.value
                assertTrue(initial.badges.isEmpty())

                viewModel.onRefresh()
                advanceUntilIdle()

                val expected = GrowthSamples.ongoing.toBadges()
                assertEquals(expected, viewModel.uiState.value.badges)
            } finally {
                Dispatchers.resetMain()
            }
        }

    /** 처음부터 실패하면 비워 둔다. 선반은 제목 줄만 그린다(리뷰 F6) */
    @Test
    fun viewModelStaysEmptyOnFirstFailure() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val viewModel = BadgeShelfViewModel(FakeGrowthRepository(error = IOException("offline")))
                viewModel.onRefresh()
                advanceUntilIdle()

                val state = viewModel.uiState.value
                assertTrue(state.badges.isEmpty())
            } finally {
                Dispatchers.resetMain()
            }
        }

    /** 읽는 중에 다시 불러도 한 번만 읽고, 끝나면 값을 채운다(리뷰 F6) */
    @Test
    fun viewModelIgnoresRefreshWhileLoading() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val gate = CompletableDeferred<Unit>()
                val repository = CountingRepository(FakeGrowthRepository(gate = gate))
                val viewModel = BadgeShelfViewModel(repository)
                viewModel.onRefresh()
                advanceUntilIdle()
                viewModel.onRefresh()
                advanceUntilIdle()
                assertEquals(1, repository.loads)

                gate.complete(Unit)
                advanceUntilIdle()
                val expected = GrowthSamples.ongoing.toBadges()
                assertEquals(expected, viewModel.uiState.value.badges)
            } finally {
                Dispatchers.resetMain()
            }
        }

    /** 조회 횟수를 세는 대역. 나머지는 [FakeGrowthRepository]에 맡긴다 */
    private class CountingRepository(
        private val delegate: FakeGrowthRepository,
    ) : GrowthRepository by delegate {
        var loads = 0
            private set

        override suspend fun loadSummary(): GrowthSummary {
            loads++
            return delegate.loadSummary()
        }
    }

    /** 미리보기라 실패를 알리지 않는다. 마지막으로 읽은 값을 둔다 */
    @Test
    fun viewModelKeepsLastBadgesOnFailure() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val repository = FakeGrowthRepository()
                val viewModel = BadgeShelfViewModel(repository)
                viewModel.onRefresh()
                advanceUntilIdle()
                val loaded = viewModel.uiState.value.badges

                repository.error = IOException("offline")
                viewModel.onRefresh()
                advanceUntilIdle()

                assertEquals(loaded, viewModel.uiState.value.badges)
            } finally {
                Dispatchers.resetMain()
            }
        }
}
