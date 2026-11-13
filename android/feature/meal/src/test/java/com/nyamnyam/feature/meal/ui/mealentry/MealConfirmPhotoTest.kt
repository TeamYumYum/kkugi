package com.nyamnyam.feature.meal.ui.mealentry

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.nyamnyam.designsystem.g.GTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** [MealConfirmPhoto]가 사진을 자르지 않고 사진 비율의 틀에 전체를 보여 주는지(S15P31E101-689 T1~T3) */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
class MealConfirmPhotoTest {
    @get:Rule val composeRule = createComposeRule()

    /** (사진, 사진 영역을 담은 폭 전체 상자). 비교는 같은 [GTheme] 밀도 안에서 잰 두 값끼리 한다 */
    private fun photoBounds(
        width: Int,
        height: Int,
    ): Pair<DpRect, DpRect> {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        composeRule.setContent {
            GTheme { Box(Modifier.fillMaxWidth().testTag(HOST)) { MealConfirmPhoto(bitmap) } }
        }
        val host = composeRule.onNodeWithTag(HOST).getUnclippedBoundsInRoot()
        return composeRule.onNodeWithContentDescription("식사 사진").getUnclippedBoundsInRoot() to host
    }

    private fun assertNear(
        expected: Dp,
        actual: Dp,
    ) = assertEquals(expected.value, actual.value, 1f)

    @Test
    fun landscapePhotoFillsWidthWithItsRatio() {
        val (photo, host) = photoBounds(400, 300)
        assertNear(host.width - HERO_PADDING * 2, photo.width)
        assertNear(photo.width * 3f / 4f, photo.height)
    }

    @Test
    fun portraitPhotoIsCappedAndCentered() {
        val (photo, host) = photoBounds(300, 400)
        assertNear(PhotoMaxHeight, photo.height)
        assertNear(PhotoMaxHeight * 3f / 4f, photo.width)
        assertNear(host.right - photo.right, photo.left - host.left)
    }

    @Test
    fun panoramaPhotoKeepsRatio() {
        val (photo, host) = photoBounds(1000, 200)
        assertNear(host.width - HERO_PADDING * 2, photo.width)
        assertNear(photo.width / 5f, photo.height)
    }

    private companion object {
        const val HOST = "host"
        val HERO_PADDING = 10.dp
    }
}
