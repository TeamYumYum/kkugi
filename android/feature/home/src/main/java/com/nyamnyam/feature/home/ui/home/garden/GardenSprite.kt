package com.nyamnyam.feature.home.ui.home.garden

import android.content.Context
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.annotation.RawRes
import androidx.annotation.RequiresApi
import androidx.compose.runtime.staticCompositionLocalOf
import com.nyamnyam.feature.home.R

/**
 * 꾸기 움직임 그림. 걷기 그림의 몸 전체 높이와 발 기준선에 맞춘다.
 *
 * @param widthRatio 걷기 그림(247x270) 대비 그리기 폭
 * @param heightRatio 걷기 그림 대비 그리기 높이
 * @param offsetYRatio 걷기 그림 높이 대비 아래로 옮길 거리. 발 기준선을 맞춘다
 * @param mirrors 왼쪽으로 걸을 때 좌우를 뒤집을지
 */
internal enum class GardenSprite(
    @param:RawRes val res: Int,
    val widthRatio: Float,
    val mirrors: Boolean,
    val heightRatio: Float = 1f,
    val offsetYRatio: Float = 0f,
) {
    Walk(R.raw.kkugi_garden_walk_loop, 1f, true),
    Idle(R.raw.kkugi_garden_idle, 1f, true),

    // 알파 128 이상 몸 높이: 걷기 28프레임 234~244px(중앙값 238), 충성 16프레임 243~245px(중앙값 244).
    // 1배이면 첫 프레임 높이가 6px 차이 나므로 238/244배로 맞춘다(허용 오차 2px).
    // 첫 프레임 발 아랫줄(알파 > 0): 걷기 y=266, 충성 y=268. 캔버스 중심 y=135에서 배율을 적용한다.
    Salute(R.raw.kkugi_garden_salute, 238f / 244f, false, 238f / 244f, (266f - 135f - (268f - 135f) * (238f / 244f)) / 270f),
}

/** 테스트에서는 해독 실패를 주입한다. 실제 해독은 IO 스레드에서만 실행한다. */
internal val LocalGardenSpriteDecoder =
    staticCompositionLocalOf<(Context, GardenSprite) -> Drawable?> {
        { context, sprite ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decodeGardenSprite(context, sprite) else null
        }
    }

internal val LocalGardenWalkSupported =
    staticCompositionLocalOf { Build.VERSION.SDK_INT >= Build.VERSION_CODES.P }

@RequiresApi(Build.VERSION_CODES.P)
private fun decodeGardenSprite(
    context: Context,
    sprite: GardenSprite,
): AnimatedImageDrawable? = ImageDecoder.decodeDrawable(ImageDecoder.createSource(context.resources, sprite.res)) as? AnimatedImageDrawable
