package com.nyamnyam.feature.home.ui.home.garden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class GardenGeometryTest {
    private val phone = GardenGeometry(width = 360f, height = 800f, density = 1f, pathFraction = .8f)

    @Test
    fun matchesMockupSizes() {
        assertEquals(204f, phone.kkugiWidth, 1e-3f)
        assertEquals(1f, phone.unit, 1e-6f)
        assertEquals(640f, phone.feetY, 1e-3f)
        assertEquals(.58f, phone.backScale, 1e-6f)
        assertEquals(.58f * 1.15f, phone.frontScale, 1e-6f)
    }

    @Test
    fun feetStandInsideThePathBand() {
        val pathTop = phone.backTop + GardenGeometry.PATH_TOP_ROW * phone.backScale
        val pathBottom = phone.backTop + GardenGeometry.PATH_BOTTOM_ROW * phone.backScale
        val share = (phone.feetY - pathTop) / (pathBottom - pathTop)
        // 앞 덤불 윗부분이 발을 가리도록 길 띠 아래쪽(75~90%)에 세운다. 기기 확인 뒤 60%에서 내렸다(2026-11-14)
        assertTrue("발이 길 띠의 $share 지점", share in .75f..<.9f)
    }

    @Test
    fun treesStayVisibleAboveKkugi() {
        // 나무 꼭대기(뒤 층 맨 윗줄)가 꾸기 머리보다 한참 위에 있다
        assertTrue(phone.backTop < phone.feetY - phone.kkugiHeight - 100f)
        assertTrue(phone.backTop > 0f)
    }

    @Test
    fun tallestFrontBushRisesAboveTheFeet() {
        // 앞 층 그림에서 가장 높이 솟은 덤불 꼭대기는 13행 근처다(원본 791행)
        val bushTop = phone.frontTop + TALLEST_BUSH_ROW * phone.frontScale
        assertTrue("덤불 꼭대기 $bushTop, 발 ${phone.feetY}", bushTop < phone.feetY - 15f)
        // 앞 층의 길 아래 끝은 뒤 층의 길 아래 끝과 같은 줄이다
        val frontPathBottom = phone.frontTop + (GardenGeometry.PATH_BOTTOM_ROW - GardenGeometry.FRONT_TOP_ROW) * phone.frontScale
        val backPathBottom = phone.backTop + GardenGeometry.PATH_BOTTOM_ROW * phone.backScale
        assertEquals(backPathBottom, frontPathBottom, 1e-3f)
    }

    @Test
    fun frontLayerCoversBackLayerBottom() {
        assertTrue(phone.frontBottom > phone.backTop + GardenGeometry.BACK_HEIGHT * phone.backScale)
    }

    @Test
    fun largeScreensCapKkugi() {
        val tablet = GardenGeometry(width = 2400f, height = 1600f, density = 2f, pathFraction = .8f)
        assertEquals(240f * 2f, tablet.kkugiWidth, 1e-3f)
        val short = GardenGeometry(width = 360f, height = 420f, density = 1f, pathFraction = .8f)
        assertEquals(420f * .3f, short.kkugiWidth, 1e-3f)
    }

    @Test
    fun layerAssetsMatchDeclaredSizes() {
        assertEquals(GardenGeometry.BACK_WIDTH to GardenGeometry.BACK_HEIGHT, webpSize("kkugi_garden_back"))
        assertEquals(GardenGeometry.FRONT_WIDTH to GardenGeometry.FRONT_HEIGHT, webpSize("kkugi_garden_front"))
    }

    /** WebP 머리에서 크기를 읽는다. 파일이 없으면 실패한다. */
    private fun webpSize(name: String): Pair<Int, Int> {
        val file = File("src/main/res/drawable-nodpi/$name.webp")
        assertTrue("${file.absolutePath} 가 없다", file.isFile)
        val b = file.readBytes()

        fun u8(i: Int) = b[i].toInt() and 0xFF

        fun u24(i: Int) = u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16)
        return when (String(b, 12, 4, Charsets.US_ASCII)) {
            "VP8X" -> (u24(24) + 1) to (u24(27) + 1)
            "VP8 " -> ((u8(26) or (u8(27) shl 8)) and 0x3FFF) to ((u8(28) or (u8(29) shl 8)) and 0x3FFF)
            "VP8L" -> {
                val bits = u8(21) or (u8(22) shl 8) or (u8(23) shl 16) or (u8(24) shl 24)
                ((bits and 0x3FFF) + 1) to (((bits shr 14) and 0x3FFF) + 1)
            }
            else -> error("알 수 없는 WebP 형식: $name")
        }
    }

    private companion object {
        const val TALLEST_BUSH_ROW = 13
    }
}
