package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.home.data.FakeHomeRepository
import com.nyamnyam.feature.home.data.HomeRepository
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.TodayCalorie
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class HomeWidgetDisplayStateTest {
    private val cache = FakeHomeWidgetCache()

    @Test
    fun clearBlocksOldSessionUntilNextSignIn() =
        runTest {
            val displayState = HomeWidgetDisplayState(loader(FakeHomeRepository()), cache)

            assertTrue(displayState.refresh() is HomeWidgetState.Content)
            displayState.clear()
            assertEquals(HomeWidgetState.SignedOut, displayState.state.value)
            assertNull(cache.read())
            assertEquals(HomeWidgetState.SignedOut, displayState.refresh())
            assertNull(cache.read())

            displayState.resumeAfterSignIn()
            assertTrue(displayState.refresh() is HomeWidgetState.Content)
        }

    /**
     * S15P31E101-465 회귀. 새로고침이 서버를 부르는 동안 401 재발급 실패로 만료 로그아웃이 일어나면, 같은 호출 안에서
     * 정리기가 [HomeWidgetDisplayState.clear]를 부르고 끝나기를 기다린다. 정리가 새로고침을 기다리면 둘 다 멈췄다.
     */
    @Test
    fun clearDuringRefreshDoesNotDeadlock() =
        runTest {
            lateinit var displayState: HomeWidgetDisplayState
            val repository =
                CallbackRepository(
                    onStreaks = {
                        displayState.clear()
                        throw ApiException(status = 401, code = "AUTH_INVALID_TOKEN")
                    },
                )
            displayState = HomeWidgetDisplayState(loader(repository), cache)

            val result = withTimeoutOrNull(TIMEOUT_MS) { displayState.refresh() }

            assertNotNull("새로고침과 정리가 서로 기다려 멈췄다", result)
            assertEquals(HomeWidgetState.SignedOut, result)
            assertEquals(HomeWidgetState.SignedOut, displayState.state.value)
        }

    /** 새로고침이 값을 받는 사이 로그아웃했으면, 받은 값을 보이지도 저장하지도 않는다 */
    @Test
    fun refreshResultAfterClearIsDiscarded() =
        runTest {
            lateinit var displayState: HomeWidgetDisplayState
            val repository = CallbackRepository(onCalorie = { displayState.clear() })
            displayState = HomeWidgetDisplayState(loader(repository), cache)

            val result = withTimeoutOrNull(TIMEOUT_MS) { displayState.refresh() }

            assertEquals(HomeWidgetState.SignedOut, result)
            assertEquals(HomeWidgetState.SignedOut, displayState.state.value)
            assertNull(cache.read())
        }

    /** 이전 세션의 새로고침이 끝나기 전에 다시 로그인해도, 이전 세션에서 받은 값은 버린다 */
    @Test
    fun refreshFromPreviousSessionIsDiscardedAfterSignIn() =
        runTest {
            lateinit var displayState: HomeWidgetDisplayState
            val repository =
                CallbackRepository(
                    onCalorie = {
                        displayState.clear()
                        displayState.resumeAfterSignIn()
                    },
                )
            displayState = HomeWidgetDisplayState(loader(repository), cache)

            assertEquals(HomeWidgetState.SignedOut, withTimeoutOrNull(TIMEOUT_MS) { displayState.refresh() })
            assertEquals(HomeWidgetState.SignedOut, displayState.state.value)
            assertNull(cache.read())

            repository.onCalorie = {}
            assertTrue(displayState.refresh() is HomeWidgetState.Content)
        }

    private fun loader(repository: HomeRepository) =
        HomeWidgetStateLoader(
            SequenceMemberProvider(WidgetFixtures.MEMBER),
            FakeSessionStore(),
            repository,
            cache,
            FakeTodayWorkoutReader(),
            Clock.fixed(Instant.parse("2026-10-21T03:05:00Z"), ZoneOffset.UTC),
        )

    /** 조회 도중에 정리기 호출을 끼워 넣는 대역. 값은 [FakeHomeRepository]의 기본값이다 */
    private class CallbackRepository(
        var onStreaks: suspend () -> Unit = {},
        var onCalorie: suspend () -> Unit = {},
    ) : HomeRepository {
        private val values = FakeHomeRepository()

        override suspend fun loadStreaks(): HomeStreaks {
            onStreaks()
            return values.loadStreaks()
        }

        override suspend fun loadTodayCalorie(): TodayCalorie {
            onCalorie()
            return values.loadTodayCalorie()
        }
    }

    private companion object {
        /** 가상 시간이다. 멈추면 이 시간이 지나 null이 된다 */
        const val TIMEOUT_MS = 5_000L
    }
}
