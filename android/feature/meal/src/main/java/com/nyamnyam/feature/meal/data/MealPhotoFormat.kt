package com.nyamnyam.feature.meal.data

import java.io.ByteArrayOutputStream
import java.io.InputStream

/** 서버로 보내기 전에 사진을 거르는 규칙. 서버 한도(`spring.servlet.multipart.max-file-size: 10MB`)와 같다. */
internal object MealPhotoFormat {
    const val MAX_BYTES = 10 * 1024 * 1024

    /** 미리보기 비트맵의 긴 변 상한. 원본은 그대로 보내고 화면에 그릴 것만 줄인다 */
    const val PREVIEW_MAX_EDGE = 1600

    const val JPEG = "image/jpeg"
    const val PNG = "image/png"
    const val WEBP = "image/webp"

    /**
     * 앞 바이트의 서명으로 형식을 정한다. 서버가 받는 JPEG·PNG·WebP만 MIME을 돌려주고, 그 밖(HEIC, GIF 등)은 null이다.
     * 파일 이름이나 선택기가 알려 준 MIME은 틀릴 수 있어 쓰지 않는다.
     */
    fun detectMimeType(header: ByteArray): String? =
        when {
            header.startsWith(0xFF, 0xD8, 0xFF) -> JPEG
            header.startsWith(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> PNG
            header.size >= 12 && header.startsWith(0x52, 0x49, 0x46, 0x46) && header.matchesAt(8, 0x57, 0x45, 0x42, 0x50) -> WEBP
            else -> null
        }

    fun fileNameFor(mimeType: String): String =
        when (mimeType) {
            PNG -> "meal.png"
            WEBP -> "meal.webp"
            else -> "meal.jpg"
        }

    /** [limit]바이트까지만 읽는다. 더 있으면 null이다. 큰 파일을 끝까지 메모리에 올리지 않는다. */
    fun readAtMost(
        input: InputStream,
        limit: Int = MAX_BYTES,
    ): ByteArray? {
        // InputStream.readNBytes는 API 33부터라 minSdk 26에서 직접 읽는다
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) return output.toByteArray()
            if (output.size() + read > limit) return null
            output.write(buffer, 0, read)
        }
    }

    private const val BUFFER_SIZE = 64 * 1024

    /** 긴 변이 [maxEdge] 이하가 되는 가장 작은 2의 거듭제곱 축소 배율(`BitmapFactory.Options.inSampleSize`). */
    fun previewSampleSize(
        width: Int,
        height: Int,
        maxEdge: Int = PREVIEW_MAX_EDGE,
    ): Int {
        var sample = 1
        while (maxOf(width, height) / sample > maxEdge) sample *= 2
        return sample
    }

    private fun ByteArray.startsWith(vararg expected: Int): Boolean = matchesAt(0, *expected)

    private fun ByteArray.matchesAt(
        offset: Int,
        vararg expected: Int,
    ): Boolean = size >= offset + expected.size && expected.indices.all { this[offset + it] == expected[it].toByte() }
}
