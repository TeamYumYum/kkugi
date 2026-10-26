package com.nyamnyam.feature.growth.ui.growthhome

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.viewinterop.AndroidView
import com.nyamnyam.feature.growth.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 꾸기 그림의 대체 텍스트(규격 7.5) */
private const val KKUGI_DESCRIPTION = "꾸기"

/** 성장 탭 꾸기를 보여 주는 방식. */
internal enum class KkugiPlayback {
    /** 움직이는 WebP를 재생한다 */
    ANIMATED,

    /** 멈춘 그림을 보여 준다 */
    STILL,
}

/**
 * 꾸기를 움직일지 정한다(플랜 S15P31E101-253 설계 결정 3). 움직이는 WebP는 API 28부터 OS가 재생하고,
 * 기기 설정의 애니메이션 배율이 0이면 회원이 움직임을 끈 것이므로 멈춘 그림을 쓴다.
 *
 * @param sdkInt 기기의 API 수준
 * @param animatorScale 기기 설정 `ANIMATOR_DURATION_SCALE`. 끄면 0이다
 */
internal fun kkugiPlayback(
    sdkInt: Int,
    animatorScale: Float,
): KkugiPlayback = if (sdkInt >= Build.VERSION_CODES.P && animatorScale > 0f) KkugiPlayback.ANIMATED else KkugiPlayback.STILL

/** 지금 기기에서 꾸기를 움직일지. 미리보기에서는 멈춘 그림이다. 걷기를 건너뛸지 정할 때도 쓴다(설계 결정 18). */
@Composable
internal fun rememberKkugiPlayback(): KkugiPlayback {
    val context = LocalContext.current
    val inspection = LocalInspectionMode.current
    return remember(inspection) { if (inspection) KkugiPlayback.STILL else context.kkugiPlayback() }
}

/** 성장 탭 블럭 위에 서 있는 꾸기. 숨 쉬듯 움직이는 10초 영상을 반복한다(247 × 270, 초당 12장). */
@Composable
internal fun AnimatedKkugi(modifier: Modifier = Modifier) {
    KkugiAnimation(raw = R.raw.kkugi_idle, still = R.drawable.kkugi_idle_still, repeat = true, modifier = modifier)
}

/** 다음 블럭으로 걸어가는 꾸기. 한 걸음 주기(28장)를 반복하고, 앞으로 가는 움직임은 부르는 쪽이 옮겨 준다(설계 결정 21). */
@Composable
internal fun WalkingKkugi(modifier: Modifier = Modifier) {
    KkugiAnimation(raw = R.raw.kkugi_walk, still = R.drawable.kkugi_idle_still, repeat = true, modifier = modifier)
}

/** 주간 운동 축하 컷신의 꾸기. 하트를 안고 뛰다가 하트를 날리고 손을 흔든다. 한 번만 재생하고 마지막 장면에 멈춘다(설계 결정 16·21). */
@Composable
internal fun CheeringKkugi(modifier: Modifier = Modifier) {
    KkugiAnimation(raw = R.raw.kkugi_cheer_heart, still = R.drawable.kkugi_cheer_still, repeat = false, modifier = modifier)
}

/**
 * 움직이는 꾸기 공통 부품. 움직일 수 있으면 `ImageDecoder`로 만든 [AnimatedImageDrawable]을 재생하고, 화면에서 사라지면 멈춘다.
 * 움직일 수 없거나 디코딩에 실패하면, 그리고 미리보기에서는 [still]을 보여 준다. 새 라이브러리를 쓰지 않는다(설계 결정 4).
 *
 * @param raw 움직이는 WebP(`res/raw`)
 * @param still 멈춘 그림
 * @param repeat true면 끝없이 반복하고, false면 한 번 재생한 뒤 마지막 장면에 멈춘다
 */
@Composable
private fun KkugiAnimation(
    @RawRes raw: Int,
    @DrawableRes still: Int,
    repeat: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val playback = rememberKkugiPlayback()
    val animated by produceState<Drawable?>(initialValue = null, playback, raw) {
        if (playback == KkugiPlayback.ANIMATED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            value = withContext(Dispatchers.Default) { decodeKkugi(context, raw, repeat) }
        }
    }
    val drawable = animated
    if (drawable == null) {
        Image(
            painter = painterResource(still),
            contentDescription = KKUGI_DESCRIPTION,
            modifier = modifier,
        )
    } else {
        AndroidView(
            factory = { viewContext ->
                ImageView(viewContext).apply {
                    // 설명은 바깥 Compose 노드가 읽게 하고, 안쪽 View는 화면 읽기 도구가 건너뛴다
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    scaleType = ImageView.ScaleType.FIT_CENTER
                }
            },
            update = { view -> view.setImageDrawable(drawable) },
            modifier = modifier.semantics { contentDescription = KKUGI_DESCRIPTION },
        )
        DisposableEffect(drawable) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) (drawable as? AnimatedImageDrawable)?.start()
            onDispose {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) (drawable as? AnimatedImageDrawable)?.stop()
            }
        }
    }
}

private fun Context.kkugiPlayback(): KkugiPlayback =
    kkugiPlayback(
        sdkInt = Build.VERSION.SDK_INT,
        animatorScale = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f),
    )

/** 디코딩에 실패하면 null을 돌려주어 멈춘 그림으로 돌아가게 한다. */
@RequiresApi(Build.VERSION_CODES.P)
private fun decodeKkugi(
    context: Context,
    @RawRes raw: Int,
    repeat: Boolean,
): Drawable? =
    runCatching {
        val drawable = ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, raw))
        (drawable as? AnimatedImageDrawable)?.repeatCount = if (repeat) AnimatedImageDrawable.REPEAT_INFINITE else 0
        drawable
    }.getOrNull()
