package com.nyamnyam.feature.growth.ui.topbar

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.DpRect
import com.nyamnyam.designsystem.g.GAppBar
import com.nyamnyam.designsystem.g.GMonthHeader
import com.nyamnyam.designsystem.g.GTheme
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeCollectionUiState
import com.nyamnyam.feature.growth.ui.badges.GBadgeCollectionScreen
import com.nyamnyam.feature.growth.ui.badges.toBadges
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** 상단 바 뒤로 버튼은 화면이 어떻게 감싸든 같은 자리에 놓이고, 달력 머리는 공통 구성 요소를 쓴다(S15P31E101-706). */
@RunWith(RobolectricTestRunner::class)
class SharedTopBarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun backBounds(): DpRect = composeRule.onNodeWithContentDescription("뒤로").getBoundsInRoot()

    @Test
    fun backButtonSitsInTheSamePlaceWhateverTheScreenWrapsItWith() {
        var variant by mutableIntStateOf(0)
        composeRule.setContent {
            GTheme {
                when (variant) {
                    0 -> GAppBar("제목", onBack = {})
                    1 ->
                        Column(Modifier.padding(horizontal = GTheme.spacing.gutter)) {
                            GAppBar("제목", onBack = {}, padHorizontal = false)
                        }
                    else -> GBadgeCollectionScreen(BadgeCollectionUiState(false, GrowthSamples.ongoing.toBadges()), {}, {})
                }
            }
        }
        val standard = backBounds()
        variant = 1
        composeRule.waitForIdle()
        assertEquals(standard, backBounds())
        variant = 2
        composeRule.waitForIdle()
        assertEquals(standard, backBounds())
    }

    @Test
    fun monthHeaderArrowsCallBackAndHonorTheLimit() {
        var previous = 0
        var next = 0
        composeRule.setContent {
            GTheme { GMonthHeader("2026년 11월", onPrevious = { previous++ }, onNext = { next++ }, canNext = false) }
        }
        composeRule.onNodeWithContentDescription("이전 달").performClick()
        composeRule.onNodeWithContentDescription("다음 달").performClick()
        assertEquals(1, previous)
        assertEquals(0, next)
    }
}
