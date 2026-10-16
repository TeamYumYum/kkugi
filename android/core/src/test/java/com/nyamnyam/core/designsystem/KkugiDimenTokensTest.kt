package com.nyamnyam.core.designsystem

import org.junit.Assert.assertEquals
import org.junit.Test

/** docs/design-system.md 2.3 간격, 2.4 모서리, 5.1 모션 표와 토큰이 같은지 확인한다. */
class KkugiDimenTokensTest {
    @Test
    fun spacingScaleMatchesSpecTable() {
        assertEquals(
            listOf(4, 8, 12, 16, 20, 24, 28, 32, 36, 40, 48, 52, 56, 64),
            listOf(
                KkugiSpacingTokens.X1,
                KkugiSpacingTokens.X2,
                KkugiSpacingTokens.X3,
                KkugiSpacingTokens.X4,
                KkugiSpacingTokens.X5,
                KkugiSpacingTokens.X6,
                KkugiSpacingTokens.X7,
                KkugiSpacingTokens.X8,
                KkugiSpacingTokens.X9,
                KkugiSpacingTokens.X10,
                KkugiSpacingTokens.X12,
                KkugiSpacingTokens.X13,
                KkugiSpacingTokens.X14,
                KkugiSpacingTokens.X16,
            ),
        )
    }

    @Test
    fun namedSpacingMatchesSpecTable() {
        assertEquals(
            listOf(16, 8, 12, 20, 6, 56),
            listOf(
                KkugiSpacingTokens.GLOBAL_GUTTER,
                KkugiSpacingTokens.BETWEEN_CHIPS,
                KkugiSpacingTokens.COMPONENT_DEFAULT,
                KkugiSpacingTokens.NAV_TO_TITLE,
                KkugiSpacingTokens.BETWEEN_TEXT,
                KkugiSpacingTokens.SCREEN_BOTTOM,
            ),
        )
    }

    @Test
    fun radiusMatchesSpecTable() {
        assertEquals(
            listOf(4, 8, 12, 16, 20, 24),
            listOf(
                KkugiRadiusTokens.R1,
                KkugiRadiusTokens.R2,
                KkugiRadiusTokens.R3,
                KkugiRadiusTokens.R4,
                KkugiRadiusTokens.R5,
                KkugiRadiusTokens.R6,
            ),
        )
    }

    @Test
    fun motionMatchesSpecTable() {
        assertEquals(
            listOf(50, 100, 150, 200, 250, 300),
            listOf(
                KkugiMotionTokens.D1,
                KkugiMotionTokens.D2,
                KkugiMotionTokens.D3,
                KkugiMotionTokens.D4,
                KkugiMotionTokens.D5,
                KkugiMotionTokens.D6,
            ),
        )
        assertEquals(listOf(0.35f, 0f, 0.35f, 1f), KkugiMotionTokens.EASING)
        assertEquals(listOf(0f, 0f, 0.15f, 1f), KkugiMotionTokens.ENTER)
        assertEquals(listOf(0.35f, 0f, 1f, 1f), KkugiMotionTokens.EXIT)
        assertEquals(listOf(0.03f, 0.4f, 0.1f, 1f), KkugiMotionTokens.ENTER_EXPRESSIVE)
    }
}
