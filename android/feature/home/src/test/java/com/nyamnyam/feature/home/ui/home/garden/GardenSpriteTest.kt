package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertEquals
import org.junit.Test

class GardenSpriteTest {
    @Test
    fun salutePreservesSourceAspectRatioWhenScaled() {
        val salute = GardenSprite.Salute
        assertEquals(247f / 270f, 247f * salute.widthRatio / (270f * salute.heightRatio), .001f)
    }

    @Test
    fun saluteBodyHeightMatchesWalkingBodyAndFeetStayOnWalkingBaseline() {
        val salute = GardenSprite.Salute
        // 알파 128 이상인 첫 프레임 몸 높이와 알파 > 0인 발 아랫줄을 비교한다.
        assertEquals(238f, 244f * salute.heightRatio, 2f)
        val saluteFeet = 135f + (268f - 135f) * salute.heightRatio + 270f * salute.offsetYRatio
        assertEquals(266f, saluteFeet, .001f)
    }
}
