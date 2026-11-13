package com.nyamnyam.feature.meal.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
import java.io.File
import java.io.IOException
import java.util.UUID
import javax.inject.Inject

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
                val mimeType = MealPhotoFormat.detectMimeType(bytes) ?: throw MealPhotoException(MealPhotoProblem.UNSUPPORTED_TYPE)
                MealPhoto(bytes = bytes, mimeType = mimeType, preview = decodePreview(bytes))
            }

        override suspend fun recognize(photo: MealPhoto): MealPhotoRecognition {
            val part =
                MultipartBody.Part.createFormData(
                    IMAGE_PART,
                    MealPhotoFormat.fileNameFor(photo.mimeType),
                    photo.bytes.toRequestBody(photo.mimeType.toMediaType()),
                )
            val response = apiCall({ service.recognizeMealPhoto(part) }) { it.data }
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
            return bitmap.rotatedBy(exifRotation(bytes))
        }

        /** 폰 카메라는 세로 사진을 가로로 저장하고 EXIF에 회전을 적는 경우가 많다. 읽지 못하면 회전하지 않는다. */
        private fun exifRotation(bytes: ByteArray): Float =
            runCatching {
                when (
                    ExifInterface(ByteArrayInputStream(bytes))
                        .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            }.getOrDefault(0f)

        private fun Bitmap.rotatedBy(degrees: Float): Bitmap {
            if (degrees == 0f) return this
            val rotated = Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply { postRotate(degrees) }, true)
            if (rotated !== this) recycle()
            return rotated
        }

        companion object {
            const val IMAGE_PART = "image"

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
