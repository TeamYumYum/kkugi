package com.nyamnyam.feature.meal.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class MealPhotoFormatTest {
    @Test
    fun detectsSupportedSignatures() {
        assertEquals(MealPhotoFormat.JPEG, MealPhotoFormat.detectMimeType(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 0)))
        assertEquals(MealPhotoFormat.PNG, MealPhotoFormat.detectMimeType(bytes(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0)))
        val webp = "RIFF".toByteArray() + bytes(0x10, 0, 0, 0) + "WEBPVP8 ".toByteArray()
        assertEquals(MealPhotoFormat.WEBP, MealPhotoFormat.detectMimeType(webp))

        assertNull(MealPhotoFormat.detectMimeType("GIF89a".toByteArray()))
        // HEIC: 4바이트 길이 뒤에 ftypheic
        assertNull(MealPhotoFormat.detectMimeType(bytes(0, 0, 0, 0x18) + "ftypheic".toByteArray()))
        // RIFF지만 WEBP가 아닌 파일(WAV)
        assertNull(MealPhotoFormat.detectMimeType("RIFF".toByteArray() + bytes(0, 0, 0, 0) + "WAVE".toByteArray()))
        assertNull(MealPhotoFormat.detectMimeType(bytes(0xFF, 0xD8)))
        assertNull(MealPhotoFormat.detectMimeType(ByteArray(0)))
    }

    @Test
    fun readsUpToLimitAndRejectsLarger() {
        val exact = ByteArray(MealPhotoFormat.MAX_BYTES) { (it % 251).toByte() }
        assertArrayEquals(exact, MealPhotoFormat.readAtMost(ByteArrayInputStream(exact)))
        assertNull(MealPhotoFormat.readAtMost(ByteArrayInputStream(ByteArray(MealPhotoFormat.MAX_BYTES + 1))))
        assertEquals(0, MealPhotoFormat.readAtMost(ByteArrayInputStream(ByteArray(0)))!!.size)
        assertEquals(10 * 1024 * 1024, MealPhotoFormat.MAX_BYTES)
    }

    @Test
    fun previewSampleSizeKeepsEnoughPixelsForFinalScaling() {
        assertEquals(1, MealPhotoFormat.previewSampleSize(1000, 800))
        assertEquals(1, MealPhotoFormat.previewSampleSize(1600, 1200))
        assertEquals(2, MealPhotoFormat.previewSampleSize(4000, 3000))
        for ((width, height) in listOf(4000 to 3000, 3000 to 4000, 20000 to 100, 12000 to 9000)) {
            val sample = MealPhotoFormat.previewSampleSize(width, height)
            assertTrue("$width×$height", maxOf(width, height) / sample >= MealPhotoFormat.PREVIEW_MAX_EDGE)
            assertTrue("$width×$height 더 줄이지 않는다", maxOf(width, height) / sample / 2 < MealPhotoFormat.PREVIEW_MAX_EDGE)
        }
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    @Test
    fun sampleSizeKeepsOddEdgesAboveTarget() {
        assertEquals(2, MealPhotoFormat.previewSampleSize(3201, 2401))
        assertEquals(2, MealPhotoFormat.previewSampleSize(2401, 3201))
    }
}
