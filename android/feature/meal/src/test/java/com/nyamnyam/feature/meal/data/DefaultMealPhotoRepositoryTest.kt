package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import android.net.Uri
import com.nyamnyam.feature.meal.data.model.Nutrition
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.math.BigDecimal
import java.util.UUID

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DefaultMealPhotoRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val captureDir = File(context.cacheDir, DefaultMealPhotoRepository.CAPTURE_DIR)

    @Test
    fun loadsSupportedPhotoWithPreview() =
        runTest {
            val png = encodedPng(width = 3200, height = 2400)
            val photo = repository().load(fileUri(png))

            assertEquals(MealPhotoFormat.PNG, photo.mimeType)
            assertArrayEquals("원본 바이트를 그대로 보낸다", png, photo.bytes)
            assertEquals(1600, photo.preview.width)
            assertEquals(1200, photo.preview.height)
        }

    // S15P31E101-719 T9. 사진을 읽을 때마다 새 요청 식별 값을 정한다. 다시 찍거나 다시 고르면 다른 값이다
    @Test
    fun eachLoadedPhotoGetsItsOwnClientUuid() =
        runTest {
            val repository = repository()
            val uri = fileUri(encodedPng(32, 32))

            val first = repository.load(uri)
            val again = repository.load(uri)

            assertEquals(first.clientUuid, UUID.fromString(first.clientUuid).toString())
            assertNotEquals(first.clientUuid, again.clientUuid)
        }

    @Test
    fun rejectsUnsupportedLargeAndBrokenPhotos() =
        runTest {
            val repository = repository()
            assertProblem(MealPhotoProblem.UNSUPPORTED_TYPE) { repository.load(fileUri("GIF89a-not-allowed".toByteArray())) }
            val tooLarge = encodedPng(16, 16) + ByteArray(MealPhotoFormat.MAX_BYTES)
            assertProblem(MealPhotoProblem.TOO_LARGE) { repository.load(fileUri(tooLarge)) }
            val brokenJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()) + ByteArray(64) { 7 }
            assertProblem(MealPhotoProblem.UNREADABLE) { repository.load(fileUri(brokenJpeg)) }
            assertProblem(MealPhotoProblem.UNREADABLE) { repository.load(Uri.fromFile(File(context.cacheDir, "missing.jpg")).toString()) }
        }

    @Test
    fun recognizeSendsImagePartAndMapsResult() =
        runTest {
            val service =
                FakeMealPhotoService(
                    """
                    {"success": true, "data": {"recognitionId": 42, "status": "RECOGNIZED", "photoUrl": "/api/v1/food-recognitions/42/photo",
                      "regions": [{"regionNo": 1, "box": null, "candidates": [
                        {"rank": 2, "foodId": null, "foodName": "집 반찬", "grams": 0,
                         "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                         "nutritionPer100g": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}},
                        {"rank": 1, "foodId": 1203, "foodName": "쌀밥", "grams": 210,
                         "nutrition": {"kcal": 273, "carbohydrateG": 59.0, "proteinG": 5.3, "fatG": 0.6},
                         "nutritionPer100g": {"kcal": 130, "carbohydrateG": 28.1, "proteinG": 2.5, "fatG": 0.3}}
                      ]}]}}
                    """.trimIndent(),
                )
            val photo = repository(service).load(fileUri(encodedPng(32, 32)))

            val result = repository(service).recognize(photo)

            val part = service.parts.single()
            val disposition = part.headers!!["Content-Disposition"]!!
            assertTrue(disposition, disposition.contains("name=\"image\""))
            assertTrue(disposition, disposition.contains("filename=\"meal.png\""))
            assertEquals("image/png", part.body.contentType().toString())
            assertArrayEquals(photo.bytes, Buffer().also(part.body::writeTo).readByteArray())
            // S15P31E101-719 T9. 사진을 읽을 때 정한 요청 식별 값을 clientUuid 파트로 함께 보낸다
            val clientUuid = service.clientUuids.single()
            assertEquals(photo.clientUuid, Buffer().also(clientUuid::writeTo).readUtf8())
            assertEquals("text/plain; charset=utf-8", clientUuid.contentType().toString())

            assertTrue(result.recognized)
            assertEquals(42L, result.recognitionId)
            // S15P31E101-660 T17. 영역 하나 안의 후보를 순위대로 옮긴다
            val region = result.regions.single()
            assertEquals(1, region.regionNo)
            assertEquals(listOf("쌀밥", "집 반찬"), region.candidates.map { it.name })
            val rice = region.candidates.first()
            assertTrue(rice.listed)
            assertEquals(1, rice.rank)
            assertEquals(1203L, rice.foodId)
            assertEquals(210, rice.grams)
            assertEquals(Nutrition(BigDecimal("273"), BigDecimal("59.0"), BigDecimal("5.3"), BigDecimal("0.6")), rice.nutrition)
            // 양을 바꾸면 다시 계산하려고 100g당 영양도 잃지 않고 옮긴다(S15P31E101-262)
            assertEquals(Nutrition(BigDecimal("130"), BigDecimal("28.1"), BigDecimal("2.5"), BigDecimal("0.3")), rice.nutritionPer100g)
            val side = region.candidates.last()
            assertFalse(side.listed)
            assertEquals(2, side.rank)
            assertNull(side.foodId)
        }

    @Test
    fun failedStatusIsNotRecognized() =
        runTest {
            val failed =
                FakeMealPhotoService(
                    """{"success": true, "data": {"recognitionId": 7, "status": "FAILED", "regions": [], "photoUrl": "/p"}}""",
                )
            val emptyRecognized =
                FakeMealPhotoService(
                    """{"success": true, "data": {"recognitionId": 8, "status": "RECOGNIZED", "regions": [], "photoUrl": "/p"}}""",
                )
            val photo = repository().load(fileUri(encodedPng(8, 8)))

            assertFalse(repository(failed).recognize(photo).recognized)
            val second = repository(emptyRecognized).recognize(photo)
            assertFalse(second.recognized)
            assertTrue(second.regions.isEmpty())
        }

    // S15P31E101-661 T30
    @Test
    fun mapsRegionBoxes() =
        runTest {
            val candidate =
                """[{"rank": 1, "foodId": null, "foodName": "쌀밥", "grams": 0,
                    "nutrition": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0},
                    "nutritionPer100g": {"kcal": 0, "carbohydrateG": 0, "proteinG": 0, "fatG": 0}}]"""
            val service =
                FakeMealPhotoService(
                    """{"success": true, "data": {"recognitionId": 9, "status": "RECOGNIZED", "photoUrl": "/p", "regions": [
                      {"regionNo": 2, "box": null, "candidates": $candidate},
                      {"regionNo": 1, "box": {"x": 0.125, "y": 0.25, "width": 0.5, "height": 0.375}, "candidates": $candidate}
                    ]}}""",
                )
            val photo = repository().load(fileUri(encodedPng(8, 8)))

            val regions = repository(service).recognize(photo).regions

            assertEquals(RegionBox(0.125f, 0.25f, 0.5f, 0.375f), regions[0].box)
            assertNull(regions[1].box)
        }

    /**
     * content URI 변환(`FileProvider.getUriForFile`)은 루트 비교에 `/`를 고정해 써서 Windows 호스트의 Robolectric에서는 실패한다.
     * 여기서는 파일 이름과 정리를 확인하고, URI 변환과 카메라 저장은 에뮬레이터에서 확인한다(플랜 3장 대체 검증).
     */
    @Test
    fun captureFilesAreCreatedAndRemoved() {
        val repository = repository()
        repository.clearCaptures()

        val first = repository.newCaptureFile()
        val second = repository.newCaptureFile()
        assertEquals(captureDir.canonicalPath, first.parentFile!!.canonicalPath)
        assertFalse("촬영마다 새 파일", first.name == second.name)
        // 카메라 앱이 쓴 것처럼 파일을 만든다
        first.writeBytes(byteArrayOf(1))
        second.writeBytes(byteArrayOf(2))
        val outside = File(context.cacheDir, "keep.txt").apply { writeBytes(byteArrayOf(3)) }

        repository.discardCapture(captureUri(first.name))
        assertEquals(listOf(second.name), captureDir.list()!!.toList())
        // 폴더 밖을 가리키는 이름이어도 폴더 안의 같은 이름만 지운다
        repository.discardCapture(captureUri("..%2Fkeep.txt"))
        assertTrue(outside.exists())

        repository.clearCaptures()
        assertEquals(0, captureDir.list()!!.size)
        assertTrue(outside.exists())
    }

    /** 플랜 S15P31E101-286 T9. 탈퇴 정리는 촬영 폴더의 임시 파일만 지운다 */
    @Test
    fun withdrawalCleanerDeletesCaptures() =
        runTest {
            val repository = repository()
            repository.newCaptureFile().writeBytes(byteArrayOf(1))
            repository.newCaptureFile().writeBytes(byteArrayOf(2))
            val outside = File(context.cacheDir, "keep-on-withdrawal.txt").apply { writeBytes(byteArrayOf(3)) }

            MealCaptureCleaner(context).clear(memberId = 7)

            assertEquals(0, captureDir.list()!!.size)
            assertTrue(outside.exists())
        }

    private fun captureUri(name: String) = "content://${context.packageName}${DefaultMealPhotoRepository.AUTHORITY_SUFFIX}/meal_photo/$name"

    private fun repository(service: FakeMealPhotoService = FakeMealPhotoService("{}")) = DefaultMealPhotoRepository(context, service)

    private fun fileUri(bytes: ByteArray): String {
        val file = File.createTempFile("photo", ".bin", context.cacheDir).apply { writeBytes(bytes) }
        return Uri.fromFile(file).toString()
    }

    private fun encodedPng(
        width: Int,
        height: Int,
    ): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }
        return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }

    private suspend fun assertProblem(
        expected: MealPhotoProblem,
        block: suspend () -> Unit,
    ) {
        try {
            block()
            fail("$expected 를 기대했다")
        } catch (e: MealPhotoException) {
            assertEquals(expected, e.problem)
        }
    }
}
