package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GardenSpriteTest {
    @Test
    fun salutePreservesSourceAspectRatioWhenScaled() {
        val salute = GardenSprite.Salute
        assertEquals(247f / 270f, 247f * salute.widthRatio / (270f * salute.heightRatio), .001f)
    }

    @Test
    fun saluteHeadWidthMatchesWalkingHeadAndFeetStayOnWalkingBaseline() {
        val salute = GardenSprite.Salute
        // 원본 첫 프레임의 머리 폭과 발 아랫줄을 비교한다.
        assertEquals(150f, 169f * salute.widthRatio, .001f)
        val saluteFeet = 135f + (268f - 135f) * salute.heightRatio + 270f * salute.offsetYRatio
        assertEquals(266f, saluteFeet, .001f)
        assertTrue(salute.heightRatio < 1f)
    }
}
