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
 * 꾸기 움직임 그림. 모두 걷기 그림과 같은 배율로 맞춰 발이 아래쪽 같은 줄에 온다.
 *
 * @param widthRatio 걷기 그림(247x270) 대비 폭. 하트 그림은 날개가 넓어 더 넓게 그린다
 * @param mirrors 왼쪽으로 걸을 때 좌우를 뒤집을지
 */
internal enum class GardenSprite(
    @param:RawRes val res: Int,
    val widthRatio: Float,
    val mirrors: Boolean,
) {
    Walk(R.raw.kkugi_garden_walk_loop, 1f, true),
    Idle(R.raw.kkugi_garden_idle, 1f, true),
    Heart(R.raw.kkugi_garden_heart, 284f / 247f, false),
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
