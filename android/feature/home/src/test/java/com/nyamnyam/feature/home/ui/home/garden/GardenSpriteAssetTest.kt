package com.nyamnyam.feature.home.ui.home.garden

import android.graphics.BitmapFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GardenSpriteAssetTest {
    @Test
    fun saluteKeepsCanvasFramesTimingLoopAndTransparentEdges() {
        val bytes = File("src/main/res/raw/kkugi_garden_salute.webp").readBytes()
        assertEquals("RIFF", String(bytes, 0, 4, Charsets.US_ASCII))
        assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
        val chunks = chunks(bytes, 12)
        val header = chunks.single { it.first == "VP8X" }.second
        assertEquals(247, header.u24(4) + 1)
        assertEquals(270, header.u24(7) + 1)
        assertTrue(header[0].toInt() and 0x12 == 0x12)
        val animation = chunks.single { it.first == "ANIM" }.second
        assertEquals(listOf<Byte>(0, 0, 0, 0), animation.take(4))
        assertEquals(1, animation.u24(3) shr 8)
        val frames = chunks.filter { it.first == "ANMF" }.map { it.second }
        assertEquals(16, frames.size)
        assertEquals(GardenMotion.REACT_MS, frames.sumOf { it.u24(12) }.toLong())
        frames.forEachIndexed { index, frame ->
            assertEquals("frame $index duration", 65, frame.u24(12))
            val x = frame.u24(0) * 2
            val y = frame.u24(3) * 2
            val width = frame.u24(6) + 1
            val height = frame.u24(9) + 1
            // ANMF 안의 정지 WebP를 해독한다. 모든 부분 프레임이 가장자리 밖에 픽셀을 만들지 않아야 한다.
            val extended = byteArrayOf(0x10, 0, 0, 0) + u24(width - 1) + u24(height - 1)
            val payload = "WEBPVP8X".toByteArray(Charsets.US_ASCII) + byteArrayOf(10, 0, 0, 0) + extended + frame.drop(16).toByteArray()
            val standalone = "RIFF".toByteArray(Charsets.US_ASCII) + u32(payload.size) + payload
            val bitmap = BitmapFactory.decodeByteArray(standalone, 0, standalone.size)
            assertNotNull("frame $index must decode", bitmap)
            requireNotNull(bitmap)
            assertEquals(width, bitmap.width)
            assertEquals(height, bitmap.height)
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            var visible = false
            var touchesEdge = false
            pixels.forEachIndexed { pixel, color ->
                if (color ushr 24 != 0) {
                    visible = true
                    val px = x + pixel % width
                    val py = y + pixel / width
                    if (px !in 1..245 || py !in 1..268) touchesEdge = true
                }
            }
            assertTrue("frame $index must contain visible pixels", visible)
            assertTrue("frame $index must leave transparent canvas edges", !touchesEdge)
            bitmap.recycle()
        }
    }

    private fun chunks(
        bytes: ByteArray,
        start: Int,
    ): List<Pair<String, ByteArray>> {
        val result = mutableListOf<Pair<String, ByteArray>>()
        var offset = start
        while (offset < bytes.size) {
            val size = bytes.u24(offset + 4) or ((bytes[offset + 7].toInt() and 0xFF) shl 24)
            result += String(bytes, offset, 4, Charsets.US_ASCII) to bytes.copyOfRange(offset + 8, offset + 8 + size)
            offset += 8 + size + size % 2
        }
        assertEquals(bytes.size, offset)
        return result
    }

    private fun ByteArray.u24(offset: Int): Int =
        (this[offset].toInt() and 0xFF) or
            ((this[offset + 1].toInt() and 0xFF) shl 8) or
            ((this[offset + 2].toInt() and 0xFF) shl 16)

    private fun u24(value: Int): ByteArray = byteArrayOf(value.toByte(), (value shr 8).toByte(), (value shr 16).toByte())

    private fun u32(value: Int): ByteArray = u24(value) + (value shr 24).toByte()
}
