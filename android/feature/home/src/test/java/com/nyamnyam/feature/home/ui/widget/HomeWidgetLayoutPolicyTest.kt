package com.nyamnyam.feature.home.ui.widget

import org.junit.Assert.assertEquals
import org.junit.Test

/** 위젯 배치 단계(플랜 S15P31E101-448 T14, D13) */
class HomeWidgetLayoutPolicyTest {
    @Test
    fun choosesTierByHeightAndFontScale() {
        assertEquals(HomeWidgetTier.FULL, HomeWidgetLayoutPolicy.tierOf(heightDp = 160f, fontScale = 1.0f))
        assertEquals(HomeWidgetTier.COMPACT, HomeWidgetLayoutPolicy.tierOf(heightDp = 130f, fontScale = 1.0f))
        assertEquals(HomeWidgetTier.COMPACT, HomeWidgetLayoutPolicy.tierOf(heightDp = 160f, fontScale = 1.3f))
        assertEquals(HomeWidgetTier.MINIMAL, HomeWidgetLayoutPolicy.tierOf(heightDp = 130f, fontScale = 1.3f))
    }

    /** 경계값은 기본 단계에 넣는다 */
    @Test
    fun boundaryIsFull() {
        assertEquals(HomeWidgetTier.FULL, HomeWidgetLayoutPolicy.tierOf(heightDp = 150f, fontScale = 1.15f))
    }

    @Test
    fun minimalNumberKeepsReadableSize() {
        assertEquals(28, HomeWidgetLayoutPolicy.numberSp(HomeWidgetTier.FULL, fontScale = 1f, normalSp = 28))
        assertEquals(18, HomeWidgetLayoutPolicy.numberSp(HomeWidgetTier.MINIMAL, fontScale = 1.3f, normalSp = 28))
        assertEquals(12, HomeWidgetLayoutPolicy.numberSp(HomeWidgetTier.MINIMAL, fontScale = 2f, normalSp = 28))
    }
}
