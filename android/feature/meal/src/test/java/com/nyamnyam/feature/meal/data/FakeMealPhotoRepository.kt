package com.nyamnyam.feature.meal.data

import android.graphics.Bitmap
import kotlinx.coroutines.CompletableDeferred

/** URI별 읽기 결과와 차례로 돌려줄 인식 결과를 정해 두는 Repository. Bitmap을 만들므로 Robolectric에서 쓴다. */
class FakeMealPhotoRepository : MealPhotoRepository {
    val loadProblems = mutableMapOf<String, MealPhotoProblem>()
    val recognizeResults = ArrayDeque<() -> MealPhotoRecognition>()

    /** 값을 넣으면 그 값이 완료될 때까지 인식 응답을 미룬다 */
    var recognizeGate: CompletableDeferred<Unit>? = null
    val loaded = mutableListOf<String>()
    val recognized = mutableListOf<MealPhoto>()
    val discarded = mutableListOf<String>()
    var clearCount = 0
    private var captureCount = 0

    override fun newCaptureUri(): String = "content://test/meal_photo/capture-${++captureCount}.jpg"

    override fun discardCapture(uri: String) {
        discarded += uri
    }

    override fun clearCaptures() {
        clearCount++
    }

    override suspend fun load(uri: String): MealPhoto {
        loaded += uri
        loadProblems[uri]?.let { throw MealPhotoException(it) }
        return MealPhoto(
            uri.toByteArray(),
            MealPhotoFormat.JPEG,
            Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888),
            clientUuid = "client-${loaded.size}",
        )
    }

    override suspend fun recognize(photo: MealPhoto): MealPhotoRecognition {
        recognized += photo
        recognizeGate?.await()
        return recognizeResults.removeFirst().invoke()
    }
}
