package com.nyamnyam.feature.home.ui.home

import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.provider.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.feature.home.ui.home.garden.GardenMotion
import com.nyamnyam.feature.home.ui.home.garden.GardenSprite
import com.nyamnyam.feature.home.ui.home.garden.LocalGardenSpriteDecoder
import com.nyamnyam.feature.home.ui.home.garden.LocalGardenWalkSupported
import com.nyamnyam.feature.home.ui.home.garden.rememberGardenMotion
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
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
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Collections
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
    fun worldMovesAndPausesOffline() {
        val walking = mutableStateOf(true)
        lateinit var motion: GardenMotion
        compose.mainClock.autoAdvance = false
        compose.setContent { motion = rememberGardenMotion(walking.value, sleeping = false, cheer = 0, random = { .5f }) }
        compose.mainClock.advanceTimeBy(1_000)
        val first = motion.front.floatValue
        assertTrue(first > 0f)
        // 앞 덤불은 뒤 층보다 빠르게 흐른다
        assertTrue(motion.front.floatValue > motion.back.floatValue)
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue(motion.front.floatValue > first)
        compose.runOnIdle { walking.value = false }
        compose.mainClock.advanceTimeByFrame()
        val stopped = motion.front.floatValue
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(stopped, motion.front.floatValue, 0f)
        compose.runOnIdle { walking.value = true }
        compose.mainClock.advanceTimeByFrame()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(1_000)
        assertTrue("stopped=$stopped, resumed=${motion.front.floatValue}", motion.front.floatValue > stopped)
    }

    @Test
    fun sleepingStopsTheWorld() {
        lateinit var motion: GardenMotion
        compose.mainClock.autoAdvance = false
        compose.setContent { motion = rememberGardenMotion(moving = true, sleeping = true, cheer = 0) }
        compose.mainClock.advanceTimeBy(2_000)
        assertEquals(0f, motion.front.floatValue, 0f)
        // 별 반짝임에 쓰는 시각은 계속 흐른다
        assertTrue(motion.seconds.floatValue > 0f)
    }

    @Test
    fun disabledAnimationsUseStillWithoutDecoding() {
        setScale(0f)
        val decodes = AtomicInteger()
        val walk = FakeWalk()
        show(decoder = { _, _ ->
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
        show(decoder = { _, _ ->
            decodes.incrementAndGet()
            throw IOException("broken webp")
        })
        compose.waitUntil { decodes.get() >= 1 }
        compose.waitForIdle()
        assertStill()
    }

    @Test
    fun sleepingNeverDecodesWalkingAnimation() {
        val decodes = AtomicInteger()
        show(sleeping = true, decoder = { _, _ ->
            decodes.incrementAndGet()
            FakeWalk()
        })
        assertAsleep()
        assertEquals(0, decodes.get())
    }

    @Test
    fun kkugiSleepsAtNightEvenOnline() {
        val decodes = AtomicInteger()
        // 한국 시각 23시
        show(clock = at("2026-11-14T14:00:00Z"), decoder = { _, _ ->
            decodes.incrementAndGet()
            FakeWalk()
        })
        assertAsleep()
        assertEquals(0, decodes.get())
    }

    @Test
    fun kkugiWakesInTheMorning() {
        val walk = FakeWalk()
        // 한국 시각 7시
        show(clock = at("2026-11-13T22:00:00Z"), decoder = { _, _ -> walk })
        compose.waitUntil(5_000) { walk.playing }
        compose.onNodeWithContentDescription(HomeTexts.SLEEPING_KKUGI).assertDoesNotExist()
    }

    @Test
    fun walkingPlaybackPausesAndDisposes() {
        val walk = FakeWalk()
        val walking = mutableStateOf(true)
        val visible = mutableStateOf(true)
        compose.setContent {
            CompositionLocalProvider(LocalGardenSpriteDecoder provides { _, _ -> walk }) {
                if (visible.value) HomeWalkingScene(walking.value, false, 0, Modifier.size(360.dp, 420.dp), clock = NOON)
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
    fun startsWithWalkThenRestsWithIdle() {
        val requested = Collections.synchronizedList(mutableListOf<GardenSprite>())
        val sprites = GardenSprite.entries.associateWith { FakeWalk() }
        // 자동 진행 중에는 무한 애니메이션 프레임이 돌지 않아 시계를 직접 민다
        compose.mainClock.autoAdvance = false
        show(decoder = { _, sprite ->
            requested += sprite
            sprites.getValue(sprite)
        })
        pumpUntil { sprites.getValue(GardenSprite.Walk).playing }
        assertEquals(listOf(GardenSprite.Walk), requested.toList())
        // 첫 걷기는 9초다. 그 뒤 쉬는 그림으로 바뀐다
        compose.mainClock.advanceTimeBy(9_500)
        pumpUntil { sprites.getValue(GardenSprite.Idle).playing }
        assertFalse(sprites.getValue(GardenSprite.Walk).playing)
    }

    @Test
    fun longPressShowsSalute() {
        val sprites = GardenSprite.entries.associateWith { FakeWalk() }
        show(decoder = { _, sprite -> sprites.getValue(sprite) })
        compose.waitUntil(5_000) { sprites.getValue(GardenSprite.Walk).playing }
        compose.onNodeWithContentDescription(HomeTexts.WALKING_KKUGI).performTouchInput { longClick() }
        compose.waitUntil(5_000) { sprites.getValue(GardenSprite.Salute).playing }
        assertFalse(sprites.getValue(GardenSprite.Walk).playing)
        compose.mainClock.advanceTimeBy(GardenMotion.REACT_MS)
        compose.waitUntil(5_000) { sprites.getValue(GardenSprite.Walk).playing }
        assertFalse(sprites.getValue(GardenSprite.Salute).playing)
    }

    @Test
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun saluteReturnsToWalkingAfterOneAnimation() =
        runTest {
            assertEquals(16L * 65, GardenMotion.REACT_MS)
            val motion = GardenMotion { .5f }
            motion.react(this)
            runCurrent()
            assertTrue(motion.reacting.value)
            advanceTimeBy(GardenMotion.REACT_MS - 1)
            runCurrent()
            assertTrue(motion.reacting.value)
            advanceTimeBy(1)
            runCurrent()
            assertFalse(motion.reacting.value)
        }

    @Test
    fun jumpDeceleratesUpAcceleratesDownAndClearsJumpingAtLanding() {
        val cheer = mutableStateOf(0)
        lateinit var motion: GardenMotion
        compose.mainClock.autoAdvance = false
        compose.setContent { motion = rememberGardenMotion(true, sleeping = false, cheer = cheer.value) }
        compose.mainClock.advanceTimeByFrame()
        compose.runOnIdle { cheer.value = 1 }
        compose.mainClock.advanceTimeBy(112)
        assertTrue(motion.jumping.value)
        // 상승 전반에 높이 절반을 넘는다. 하강 전반에는 아직 높이 절반보다 위에 있다.
        assertTrue(motion.jump.value < -GardenMotion.JUMP_HEIGHT / 2)
        compose.mainClock.advanceTimeBy(176)
        assertTrue(motion.jump.value < -GardenMotion.JUMP_HEIGHT / 2)
        compose.mainClock.advanceTimeBy(300)
        assertEquals(0f, motion.jump.value, 0f)
        assertFalse(motion.jumping.value)
    }

    @Test
    fun walkingAnimationStopsDuringJumpAndResumesAfterLanding() {
        val walk = FakeWalk()
        val cheer = mutableStateOf(0)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalGardenSpriteDecoder provides { _, _ -> walk }) {
                HomeWalkingScene(true, false, cheer.value, Modifier.size(360.dp, 420.dp), clock = NOON)
            }
        }
        pumpUntil { walk.playing }
        compose.runOnIdle { cheer.value = 1 }
        compose.mainClock.advanceTimeBy(112)
        compose.waitForIdle()
        assertFalse(walk.playing)
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue(walk.playing)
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
        show(supported = false, decoder = { _, _ ->
            decodes.incrementAndGet()
            error("미지원 상태에서는 해독하면 안 된다")
        })
        assertStill()
        assertEquals(0, decodes.get())
    }

    @Test
    fun playbackFailureUsesStill() {
        val walk = FakeWalk(fail = true)
        show(decoder = { _, _ -> walk })
        compose.waitUntil { walk.starts > 0 }
        compose.waitForIdle()
        assertStill()
        assertFalse(walk.playing)
    }

    private fun show(
        sleeping: Boolean = false,
        supported: Boolean = true,
        clock: Clock = NOON,
        decoder: (Context, GardenSprite) -> Drawable?,
    ) {
        compose.setContent {
            CompositionLocalProvider(
                LocalGardenSpriteDecoder provides decoder,
                LocalGardenWalkSupported provides supported,
            ) {
                HomeWalkingScene(true, sleeping, 0, Modifier.size(360.dp, 420.dp), clock = clock)
            }
        }
    }

    private fun pumpUntil(condition: () -> Boolean) {
        repeat(PUMP_LIMIT) {
            if (condition()) return
            compose.mainClock.advanceTimeByFrame()
            Thread.sleep(PUMP_SLEEP_MS)
        }
        assertTrue("조건이 끝내 참이 되지 않았다", condition())
    }

    private fun assertStill() {
        compose.onNodeWithTag("home-garden-still", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("home-garden-animation").assertDoesNotExist()
        compose.onNodeWithContentDescription(HomeTexts.WALKING_KKUGI).assertExists()
    }

    private fun assertAsleep() {
        compose.onNodeWithContentDescription(HomeTexts.SLEEPING_KKUGI).assertExists()
        compose.onNodeWithContentDescription(HomeTexts.WALKING_KKUGI).assertDoesNotExist()
        compose.onNodeWithTag("home-garden-animation").assertDoesNotExist()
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

    private companion object {
        /** 한국 시각 정오. 밤에 테스트를 돌려도 꾸기가 잠들지 않게 시각을 고정한다. */
        const val PUMP_LIMIT = 200
        const val PUMP_SLEEP_MS = 10L

        val NOON: Clock = at("2026-11-14T03:00:00Z")

        fun at(instant: String): Clock = Clock.fixed(Instant.parse(instant), ZoneOffset.UTC)
    }
}
