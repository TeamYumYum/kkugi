package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.feature.home.data.FakeHomeRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class HomeWidgetDisplayStateTest {
    @Test
    fun clearBlocksOldSessionUntilNextSignIn() =
        runTest {
            val cache = FakeHomeWidgetCache()
            val loader =
                HomeWidgetStateLoader(
                    SequenceMemberProvider(WidgetFixtures.MEMBER),
                    FakeSessionStore(),
                    FakeHomeRepository(),
                    cache,
                    FakeTodayWorkoutReader(),
                    Clock.fixed(Instant.parse("2026-10-21T03:05:00Z"), ZoneOffset.UTC),
                )
            val displayState = HomeWidgetDisplayState(loader, cache)

            assertTrue(displayState.refresh() is HomeWidgetState.Content)
            displayState.clear()
            assertEquals(HomeWidgetState.SignedOut, displayState.state.value)
            assertNull(cache.read())
            assertEquals(HomeWidgetState.SignedOut, displayState.refresh())
            assertNull(cache.read())

            displayState.resumeAfterSignIn()
            assertTrue(displayState.refresh() is HomeWidgetState.Content)
        }
}
