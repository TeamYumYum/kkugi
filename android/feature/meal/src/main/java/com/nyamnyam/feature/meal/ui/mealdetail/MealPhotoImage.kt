package com.nyamnyam.feature.meal.ui.mealdetail

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import com.nyamnyam.designsystem.component.KkugiSkeleton
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.meal.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 화면에 그릴 사진의 긴 변 최대 픽셀. 원본을 그대로 펼쳐 메모리를 크게 쓰지 않게 줄여 읽는다 */
private const val MAX_PHOTO_EDGE_PX = 1440

/**
 * 메모리에 있는 사진 바이트를 백그라운드 스레드에서 줄여 읽어 그린다(D4). 파일로 남기지 않는다(ADR-0023).
 * 읽는 동안은 스켈레톤을, 이미지로 읽지 못하면 안내를 보인다.
 */
@Composable
internal fun MealPhotoImage(
    bytes: ByteArray,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val decoded by produceState<PhotoDecode>(initialValue = PhotoDecode.Pending, bytes) {
        value = withContext(Dispatchers.Default) { decode(bytes)?.let { PhotoDecode.Done(it) } ?: PhotoDecode.Unreadable }
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        when (val state = decoded) {
            PhotoDecode.Pending -> KkugiSkeleton(modifier = Modifier.fillMaxSize())
            PhotoDecode.Unreadable ->
                Text(
                    text = stringResource(R.string.meal_detail_photo_unreadable),
                    style = KkugiTheme.typography.t4,
                    color = KkugiTheme.colors.fgNeutralMuted,
                )
            is PhotoDecode.Done ->
                Image(
                    bitmap = state.bitmap,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
        }
    }
}

private sealed interface PhotoDecode {
    data object Pending : PhotoDecode

    data object Unreadable : PhotoDecode

    data class Done(
        val bitmap: ImageBitmap,
    ) : PhotoDecode
}

/** 크기만 먼저 읽고, 더 줄이면 긴 변이 [MAX_PHOTO_EDGE_PX]보다 작아지기 직전까지 2의 거듭제곱으로 줄여 읽는다 */
private fun decode(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_PHOTO_EDGE_PX) sample *= 2
    val options = BitmapFactory.Options().apply { inSampleSize = sample }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}
