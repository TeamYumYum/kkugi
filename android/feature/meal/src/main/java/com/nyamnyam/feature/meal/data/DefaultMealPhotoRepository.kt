package com.nyamnyam.feature.meal.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.MealPhotoRecognitionResponse
import com.nyamnyam.core.network.generated.model.RecognitionCandidateResponse
import com.nyamnyam.core.network.service.MealPhotoService
import com.nyamnyam.feature.meal.data.model.Nutrition
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * 시스템 카메라·사진 선택기가 준 URI를 읽어 기존 `POST /api/v1/food-recognitions` 계약으로 보낸다(S15P31E101-252).
 * 촬영 파일은 [captureDir]에만 만들고, 읽은 뒤나 취소한 뒤 곧바로 지운다. 사진을 기기에 보관하지 않는다(ADR-0023).
 */
class DefaultMealPhotoRepository
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val service: MealPhotoService,
    ) : MealPhotoRepository {
        private val captureDir: File get() = File(context.cacheDir, CAPTURE_DIR)
        private val authority: String get() = "${context.packageName}$AUTHORITY_SUFFIX"

        override fun newCaptureUri(): String = FileProvider.getUriForFile(context, authority, newCaptureFile()).toString()

        /** 촬영마다 새 이름을 정한다. 파일은 카메라 앱이 쓸 때 생긴다 */
        internal fun newCaptureFile(): File = File(captureDir.apply { mkdirs() }, "capture-${UUID.randomUUID()}.jpg")

        override fun discardCapture(uri: String) {
            val name = uri.toUri().lastPathSegment ?: return
            // 이 폴더의 파일 이름만 받아 지운다. 다른 경로를 가리키는 URI로 폴더 밖 파일을 지우지 않는다
            File(captureDir, File(name).name).delete()
        }

        override fun clearCaptures() {
            captureDir.listFiles()?.forEach { it.delete() }
        }

        override suspend fun load(uri: String): MealPhoto =
            withContext(Dispatchers.IO) {
                val bytes =
                    try {
                        val input =
                            context.contentResolver.openInputStream(uri.toUri())
                                ?: throw MealPhotoException(MealPhotoProblem.UNREADABLE)
                        input.use { MealPhotoFormat.readAtMost(it) } ?: throw MealPhotoException(MealPhotoProblem.TOO_LARGE)
                    } catch (e: MealPhotoException) {
                        throw e
                    } catch (e: IOException) {
                        throw MealPhotoException(MealPhotoProblem.UNREADABLE, e)
                    } catch (e: SecurityException) {
                        // 프로세스가 다시 만들어져 선택기의 읽기 허가가 사라진 경우 등
                        throw MealPhotoException(MealPhotoProblem.UNREADABLE, e)
                    } catch (e: IllegalArgumentException) {
                        throw MealPhotoException(MealPhotoProblem.UNREADABLE, e)
                    }
                MealPhotoFormat.detectMimeType(bytes) ?: throw MealPhotoException(MealPhotoProblem.UNSUPPORTED_TYPE)
                // 사진마다 새 요청 식별 값을 정한다. 다시 보내기는 이 사진을 그대로 쓰므로 같은 값이 간다(S15P31E101-719)
                val prepared = decodePreview(bytes)
                val jpeg =
                    try {
                        ByteArrayOutputStream().use { output ->
                            if (!prepared.compress(Bitmap.CompressFormat.JPEG, 85, output)) {
                                throw MealPhotoException(MealPhotoProblem.UNREADABLE)
                            }
                            output.toByteArray()
                        }
                    } finally {
                        prepared.recycle()
                    }
                // 손실 압축 뒤의 픽셀을 화면에서도 쓴다. 탐지 상자와 사진의 기준이 같아진다.
                val preview =
                    BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
                        ?: throw MealPhotoException(MealPhotoProblem.UNREADABLE)
                MealPhoto(bytes = jpeg, mimeType = MealPhotoFormat.JPEG, preview = preview, clientUuid = UUID.randomUUID().toString())
            }

        override suspend fun recognize(photo: MealPhoto): MealPhotoRecognition {
            val part =
                MultipartBody.Part.createFormData(
                    IMAGE_PART,
                    MealPhotoFormat.fileNameFor(photo.mimeType),
                    photo.bytes.toRequestBody(photo.mimeType.toMediaType()),
                )
            val clientUuid = photo.clientUuid.toRequestBody(TEXT_PLAIN)
            val response = apiCall({ service.recognizeMealPhoto(part, clientUuid) }) { it.data }
            return response.toRecognition()
        }

        /** 경계만 먼저 읽어 축소 배율을 정한 뒤 디코딩한다. 큰 사진도 긴 변 1600px 안팎의 비트맵만 만든다. */
        private fun decodePreview(bytes: ByteArray): Bitmap {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw MealPhotoException(MealPhotoProblem.UNREADABLE)
            val options =
                BitmapFactory.Options().apply {
                    inSampleSize =
                        MealPhotoFormat.previewSampleSize(bounds.outWidth, bounds.outHeight)
                }
            val bitmap =
                try {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                } catch (e: OutOfMemoryError) {
                    throw MealPhotoException(MealPhotoProblem.UNREADABLE, e)
                } ?: throw MealPhotoException(MealPhotoProblem.UNREADABLE)
            val scaled =
                if (maxOf(bitmap.width, bitmap.height) > MealPhotoFormat.PREVIEW_MAX_EDGE) {
                    val ratio = MealPhotoFormat.PREVIEW_MAX_EDGE.toDouble() / maxOf(bitmap.width, bitmap.height)
                    try {
                        Bitmap.createScaledBitmap(
                            bitmap,
                            (bitmap.width * ratio).roundToInt().coerceAtLeast(1),
                            (bitmap.height * ratio).roundToInt().coerceAtLeast(1),
                            true,
                        )
                    } finally {
                        bitmap.recycle()
                    }
                } else {
                    bitmap
                }
            return scaled.orientedBy(exifOrientation(bytes))
        }

        /** 폰 카메라는 세로 사진을 가로로 저장하고 EXIF에 방향을 적는 경우가 많다. 읽지 못하면 방향을 바꾸지 않는다. */
        private fun exifOrientation(bytes: ByteArray): Int =
            runCatching {
                ExifInterface(ByteArrayInputStream(bytes))
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        companion object {
            const val IMAGE_PART = "image"
            private val TEXT_PLAIN = "text/plain; charset=utf-8".toMediaType()

            /** `res/xml/meal_photo_paths.xml`의 cache-path와 같아야 한다 */
            const val CAPTURE_DIR = "meal-photo"

            /** 매니페스트의 provider authorities(`${applicationId}.mealphoto`)와 같아야 한다 */
            const val AUTHORITY_SUFFIX = ".mealphoto"
        }
    }

internal fun MealPhotoRecognitionResponse.toRecognition(): MealPhotoRecognition {
    val recognizedRegions =
        regions
            .sortedBy { it.regionNo }
            .map { region ->
                RecognizedRegion(
                    regionNo = region.regionNo,
                    candidates = region.candidates.sortedBy { it.rank }.map { it.toFood() },
                    box = region.box?.let { RegionBox(it.x.toFloat(), it.y.toFloat(), it.width.toFloat(), it.height.toFloat()) },
                )
            }.filter { it.candidates.isNotEmpty() }
    // RECOGNIZED인데 후보가 비면 회원이 고를 음식이 없으므로 인식 실패와 같게 다룬다
    val recognized = status == MealPhotoRecognitionResponse.Status.RECOGNIZED && recognizedRegions.isNotEmpty()
    return MealPhotoRecognition(
        recognitionId = recognitionId,
        recognized = recognized,
        regions = if (recognized) recognizedRegions else emptyList(),
    )
}

private fun RecognitionCandidateResponse.toFood() =
    RecognizedFood(
        rank = rank,
        foodId = foodId,
        name = foodName,
        grams = grams,
        nutrition = nutrition.let { Nutrition(it.kcal, it.carbohydrateG, it.proteinG, it.fatG) },
        nutritionPer100g = nutritionPer100g.let { Nutrition(it.kcal, it.carbohydrateG, it.proteinG, it.fatG) },
    )
