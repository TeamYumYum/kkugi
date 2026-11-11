package com.nyamnyam.feature.meal.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 상세·수정 화면의 큰 사진 긴 변 최대 픽셀. 원본을 그대로 펼쳐 메모리를 크게 쓰지 않게 줄여 읽는다 */
internal const val MEAL_PHOTO_MAX_EDGE_PX = 1440

/** 목록 카드 사진(52·44dp)의 긴 변 최대 픽셀. 3배율 화면에서도 칸보다 충분히 크다 */
internal const val MEAL_THUMB_MAX_EDGE_PX = 360

/**
 * 서버에서 받은 사진 바이트를 백그라운드 스레드에서 줄여 읽는다. 읽는 동안과 읽지 못했을 때는 null이다.
 * 받은 바이트는 업로드한 원본(최대 10MB)이라, 컴포지션 안에서 원본 해상도로 펼치면 화면이 멈추고 메모리를 크게 쓴다.
 * 파일로 남기지 않는다(ADR-0023).
 */
@Composable
internal fun rememberDecodedMealPhoto(
    bytes: ByteArray?,
    maxEdgePx: Int = MEAL_PHOTO_MAX_EDGE_PX,
): Bitmap? {
    val bitmap by produceState<Bitmap?>(initialValue = null, bytes, maxEdgePx) {
        value = bytes?.let { withContext(Dispatchers.Default) { decodeMealPhoto(it, maxEdgePx) } }
    }
    return bitmap
}

/** 크기만 먼저 읽고, 더 줄이면 긴 변이 [maxEdgePx]보다 작아지기 직전까지 2의 거듭제곱으로 줄여 읽는다. 이미지가 아니면 null */
internal fun decodeMealPhoto(
    bytes: ByteArray,
    maxEdgePx: Int,
): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSizeFor(bounds.outWidth, bounds.outHeight, maxEdgePx) }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
}

/** 긴 변을 2의 거듭제곱으로 나눠 [maxEdgePx] 이상을 유지하는 가장 큰 배율. 원본이 이미 작으면 1이다 */
internal fun sampleSizeFor(
    width: Int,
    height: Int,
    maxEdgePx: Int,
): Int {
    var sample = 1
    while (maxOf(width, height) / (sample * 2) >= maxEdgePx) sample *= 2
    return sample
}
