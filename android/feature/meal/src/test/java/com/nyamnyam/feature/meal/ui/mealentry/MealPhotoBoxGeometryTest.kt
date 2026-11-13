package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 탐지 상자의 좌표 변환과 누른 점 판정(S15P31E101-661 T31·T32). Compose 없이 순수 계산만 본다 */
class MealPhotoBoxGeometryTest {
    private val density = 2.5f
    private val slackPx = BOX_TAP_SLACK_DP * density

    // T31
    @Test
    fun normalizedBoxTimesFrameSize() {
        val box = Rect(0.1f, 0.25f, 0.6f, 0.75f)
        listOf(Triple(320f, 240f, "가로"), Triple(180f, 240f, "세로"), Triple(1000f, 200f, "파노라마")).forEach { (w, h, name) ->
            val rect = normalizedBoxToFrame(box, w, h)

            assertEquals(name, 0.1f * w, rect.left, 1f)
            assertEquals(name, 0.25f * h, rect.top, 1f)
            assertEquals(name, 0.5f * w, rect.width, 1f)
            assertEquals(name, 0.5f * h, rect.height, 1f)
        }
    }

    @Test
    fun boxOutsideFrameIsClamped() {
        val rect = normalizedBoxToFrame(Rect(-0.1f, 0.5f, 1.2f, 1.1f), 100f, 100f)

        assertEquals(Rect(0f, 50f, 100f, 100f), rect)
    }

    // T32
    @Test
    fun hitTestPicksSmallestContainingBox() {
        val big = Rect(0f, 0f, 400f, 400f)
        val small = Rect(100f, 100f, 200f, 200f)

        assertEquals(1, hitTestBox(listOf(big, small), Offset(150f, 150f), slackPx))
        assertEquals(0, hitTestBox(listOf(big, small), Offset(300f, 300f), slackPx))
    }

    // T32
    @Test
    fun nearMissWithin24dp() {
        val box = Rect(100f, 100f, 200f, 200f)

        assertEquals(0, hitTestBox(listOf(box), Offset(200f + 20f * density, 150f), slackPx))
        assertNull(hitTestBox(listOf(box), Offset(200f + 30f * density, 150f), slackPx))
        assertNull(hitTestBox(emptyList(), Offset(0f, 0f), slackPx))
    }

    @Test
    fun nearMissPicksNearestBox() {
        val left = Rect(0f, 0f, 50f, 50f)
        val right = Rect(80f, 0f, 130f, 50f)

        assertEquals(1, hitTestBox(listOf(left, right), Offset(70f, 25f), slackPx))
    }
}
