package com.nyamnyam.feature.meal.ui.mealphoto

import android.provider.Settings
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.g.GTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 플랜 S15P31E101-757. 인식 중 화면의 스캔 선이 오르내리고, 애니메이션을 끈 기기에서는 멈춘다 */
@RunWith(RobolectricTestRunner::class)
class MealPhotoRecognizingScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val resolver get() = ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver

    @After
    fun restoreAnimationScale() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    // T1. 시간이 지나면 스캔 선의 높이가 바뀐다
    @Test
    fun scanLineMovesOverTime() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { GTheme { MealPhotoRecognizingScreen(preview = null, onClose = {}) } }
        composeRule.mainClock.advanceTimeByFrame()
        val start = lineTop()

        composeRule.mainClock.advanceTimeBy(SWEEP_HALF_MS)

        assertNotEquals(start, lineTop(), 0.5f)
    }

    // T2. 기기에서 애니메이션을 껐으면 시간이 지나도 선이 그 자리에 머문다
    @Test
    fun scanLineStaysStillWhenAnimationsOff() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { GTheme { MealPhotoRecognizingScreen(preview = null, onClose = {}) } }
        composeRule.mainClock.advanceTimeByFrame()
        val start = lineTop()

        composeRule.mainClock.advanceTimeBy(SWEEP_HALF_MS)

        assertEquals(start, lineTop(), 0.01f)
    }

    private fun lineTop(): Float =
        composeRule
            .onNodeWithTag(SCAN_LINE_TAG, useUnmergedTree = true)
            .getBoundsInRoot()
            .top.value

    private companion object {
        const val SWEEP_HALF_MS = 800L
    }
}
