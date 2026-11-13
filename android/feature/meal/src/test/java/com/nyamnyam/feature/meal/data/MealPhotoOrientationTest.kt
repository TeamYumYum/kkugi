package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import android.media.ExifInterface
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

/** 미리보기가 EXIF 방향을 반영해 정방향이 되는지(S15P31E101-661 T37). 뒤집힌 방향(2·4·5·7)이 핵심이다 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MealPhotoOrientationTest {
    // 3x2 사진. 저장된 픽셀 (x, y)는 모두 다른 색이다
    private fun stored(): Bitmap =
        Bitmap.createBitmap(3, 2, Bitmap.Config.ARGB_8888).also { bitmap ->
            for (x in 0 until 3) for (y in 0 until 2) bitmap.setPixel(x, y, color(x, y))
        }

    private fun color(
        x: Int,
        y: Int,
    ) = 0xFF000000.toInt() or ((x * 80 + 20) shl 16) or ((y * 100 + 40) shl 8)

    private fun assertOriented(
        orientation: Int,
        width: Int,
        height: Int,
        source: (x: Int, y: Int) -> Pair<Int, Int>,
    ) {
        val oriented = stored().orientedBy(orientation)

        assertEquals(width, oriented.width)
        assertEquals(height, oriented.height)
        for (x in 0 until width) {
            for (y in 0 until height) {
                val (sx, sy) = source(x, y)
                assertEquals("orientation $orientation at ($x, $y)", color(sx, sy), oriented.getPixel(x, y))
            }
        }
    }

    // S15P31E101-661 T37
    @Test
    fun previewAppliesMirroredExif() {
        assertOriented(ExifInterface.ORIENTATION_FLIP_HORIZONTAL, 3, 2) { x, y -> 2 - x to y }
        assertOriented(ExifInterface.ORIENTATION_FLIP_VERTICAL, 3, 2) { x, y -> x to 1 - y }
        assertOriented(ExifInterface.ORIENTATION_TRANSPOSE, 2, 3) { x, y -> y to x }
        assertOriented(ExifInterface.ORIENTATION_TRANSVERSE, 2, 3) { x, y -> 2 - y to 1 - x }
    }

    @Test
    fun previewKeepsAppliedRotations() {
        assertOriented(ExifInterface.ORIENTATION_NORMAL, 3, 2) { x, y -> x to y }
        assertOriented(ExifInterface.ORIENTATION_ROTATE_180, 3, 2) { x, y -> 2 - x to 1 - y }
        assertOriented(ExifInterface.ORIENTATION_ROTATE_90, 2, 3) { x, y -> y to 1 - x }
        assertOriented(ExifInterface.ORIENTATION_ROTATE_270, 2, 3) { x, y -> 2 - y to x }
    }
}
