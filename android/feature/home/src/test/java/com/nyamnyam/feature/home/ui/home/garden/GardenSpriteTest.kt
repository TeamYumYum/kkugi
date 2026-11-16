package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GardenSpriteTest {
    @Test
    fun heartPreservesSourceAspectRatioWhenScaled() {
        val heart = GardenSprite.Heart
        assertEquals(284f / 270f, 247f * heart.widthRatio / (270f * heart.heightRatio), .001f)
    }

    @Test
    fun heartHeadWidthMatchesWalkingHeadAndFeetStayOnWalkingBaseline() {
        val heart = GardenSprite.Heart
        // 원본 첫 프레임의 머리 폭과 발 아랫줄을 비교한다.
        assertEquals(145f, 182f * heart.heightRatio, 1f)
        val heartFeet = 135f + (251f - 135f) * heart.heightRatio + 270f * heart.offsetYRatio
        assertEquals(266f, heartFeet, .001f)
        assertTrue(heart.heightRatio < 1f)
    }
}
