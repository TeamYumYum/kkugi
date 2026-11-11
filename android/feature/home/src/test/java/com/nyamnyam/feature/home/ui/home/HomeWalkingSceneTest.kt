package com.nyamnyam.feature.home.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.AnimatedImageDrawable
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class HomeWalkingSceneTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var previousScale = 1f

    @Before
    fun enableAnimations() {
        previousScale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        setScale(1f)
    }

    @After
    fun restoreAnimations() {
        setScale(previousScale)
    }

    @Test
    fun backgroundMovesAndPausesOffline() {
        val walking = mutableStateOf(true)
        lateinit var motion: GardenMotion
        compose.mainClock.autoAdvance = false
        compose.setContent { motion = rememberGardenMotion(walking.value, sleeping = false, cheer = 0) }
        compose.mainClock.advanceTimeBy(1_000)
        val first = motion.phase.value
        assertTrue(first > 0f)
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(motion.phase.value > first)
        compose.runOnIdle { walking.value = false }
        compose.mainClock.advanceTimeByFrame()
        val stopped = motion.phase.value
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(stopped, motion.phase.value, 0f)
        compose.runOnIdle { walking.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("stopped=$stopped, resumed=${motion.phase.value}", motion.phase.value > stopped)
    }

    @Test
    fun disabledAnimationsUseStillWithoutDecoding() {
        setScale(0f)
        val decodes = AtomicInteger()
        val walk = FakeWalk()
        show(decoder = {
            decodes.incrementAndGet()
            walk
        })
        assertStill()
        assertEquals(0, decodes.get())
        compose.runOnIdle { setScale(1f) }
        compose.waitForIdle()
        compose.waitUntil(5_000) { walk.playing }
        compose.onNodeWithTag("home-garden-still", useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { setScale(0f) }
        compose.waitForIdle()
        assertStill()
        assertFalse(walk.playing)
    }

    @Test
    fun decodeFailureUsesStill() {
        val decodes = AtomicInteger()
        show(decoder = {
            decodes.incrementAndGet()
            throw IOException("broken webp")
        })
        compose.waitUntil { decodes.get() == 1 }
        compose.waitForIdle()
        assertStill()
    }

    @Test
    fun sleepingNeverDecodesWalkingAnimation() {
        val decodes = AtomicInteger()
        show(sleeping = true, decoder = {
            decodes.incrementAndGet()
            FakeWalk()
        })
        compose.onNodeWithContentDescription(HomeTexts.SLEEPING_KKUGI).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.WALKING_KKUGI).assertDoesNotExist()
        compose.onNodeWithTag("home-garden-animation").assertDoesNotExist()
        assertEquals(0, decodes.get())
    }

    @Test
    fun walkingPlaybackPausesAndDisposes() {
        val walk = FakeWalk()
        val walking = mutableStateOf(true)
        val visible = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalGardenWalkDecoder provides { walk }) {
                if (visible.value) HomeWalkingScene(walking.value, false, 0, Modifier.size(360.dp, 420.dp))
            }
        }
        compose.waitUntil(5_000) { walk.playing }
        compose.onNodeWithTag("home-garden-animation").assertExists()
        compose.runOnIdle { walking.value = false }
        compose.waitForIdle()
        assertFalse(walk.playing)
        compose.runOnIdle { walking.value = true }
        compose.waitForIdle()
        compose.waitUntil(5_000) { walk.playing }
        compose.runOnIdle { visible.value = false }
        compose.waitForIdle()
        assertFalse(walk.playing)
        assertEquals(null, walk.callback)
    }

    @Test
    fun cheerJumpsOnce() {
        val cheer = mutableStateOf(0)
        val moving = mutableStateOf(true)
        lateinit var motion: GardenMotion
        compose.mainClock.autoAdvance = false
        compose.setContent { motion = rememberGardenMotion(moving.value, sleeping = false, cheer = cheer.value) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { cheer.value = 1 }
        compose.mainClock.advanceTimeBy(120)
        assertTrue(motion.jump.value < 0f)
        compose.mainClock.advanceTimeBy(600)
        assertEquals(0f, motion.jump.value, 0f)
        compose.runOnIdle { moving.value = false }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { moving.value = true }
        compose.mainClock.advanceTimeBy(120)
        assertEquals(0f, motion.jump.value, 0f)
    }

    @Test
    fun unsupportedApiUsesStill() {
        val decodes = AtomicInteger()
        show(supported = false, decoder = {
            decodes.incrementAndGet()
            error("미지원 상태에서는 해독하면 안 된다")
        })
        assertStill()
        assertEquals(0, decodes.get())
    }

    @Test
    fun playbackFailureUsesStill() {
        val walk = FakeWalk(fail = true)
        show(decoder = { walk })
        compose.waitUntil { walk.starts > 0 }
        compose.waitForIdle()
        assertStill()
        assertFalse(walk.playing)
    }

    private fun show(
        sleeping: Boolean = false,
        supported: Boolean = true,
        decoder: (Context) -> AnimatedImageDrawable?,
    ) {
        compose.setContent {
            CompositionLocalProvider(
                LocalGardenWalkDecoder provides decoder,
                LocalGardenWalkSupported provides supported,
            ) {
                HomeWalkingScene(true, sleeping, 0, Modifier.size(360.dp, 420.dp))
            }
        }
    }

    private fun assertStill() {
        compose.onNodeWithTag("home-garden-still", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("home-garden-animation").assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.WALKING_KKUGI).assertExists()
    }

    private fun setScale(scale: Float) {
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
        // Robolectric의 Settings 대역에는 실제 설정 제공자의 변경 알림이 없다.
        context.contentResolver.notifyChange(Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), null)
    }

    private class FakeWalk(
        private val fail: Boolean = false,
    ) : AnimatedImageDrawable() {
        var starts = 0
        var playing = false

        override fun draw(canvas: Canvas) = Unit

        override fun setRepeatCount(repeatCount: Int) = Unit

        override fun getIntrinsicWidth() = 247

        override fun getIntrinsicHeight() = 270

        override fun start() {
            starts++
            if (fail) throw IllegalStateException("playback failed")
            playing = true
        }

        override fun stop() {
            playing = false
        }

        override fun isRunning() = playing
    }
}
