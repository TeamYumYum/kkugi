package com.nyamnyam.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 음식 사진 틀의 상태(규격 3). */
enum class KkugiFoodPhotoState {
    /** 사진이 있다. `content`로 받은 이미지를 둥글게 잘라 보여 준다 */
    Photo,

    /** 사진이 없다. 회색 점선 틀에 카메라 아이콘(식사 목록, 홈 빈 끼니) */
    Empty,

    /** 사진은 보관했고 저장을 기다린다. 주황 점선 틀에 시계 아이콘(오프라인) */
    Pending,

    /** 사진 인식이 끝났다. 파란 점선 틀에 돋보기 반짝임 아이콘 */
    Recognized,
}

/**
 * 꾸기 음식 사진 틀(규격 3). 정사각이며 기본은 56dp, 모서리 12dp다.
 * 식사 검색 목록은 48dp에 모서리 10dp, 균형 코칭은 48dp에 12dp, 직전 식사는 72dp에 14dp처럼 화면마다 달라서 [size]와 [radius]로 받는다.
 *
 * [state]가 [KkugiFoodPhotoState.Photo]이고 [content]가 있으면 [content]를 틀 크기로 채워 둥글게 자른다.
 * 이미지는 `Image(painter, contentDescription, contentScale = ContentScale.Crop)`처럼 넘기면 틀을 가득 채운다.
 * [content]가 없으면 사진이 없는 [KkugiFoodPhotoState.Empty]와 같게 그린다.
 * 나머지 상태는 점선 틀 안에 22dp 아이콘이 가운데 놓인다. 점선은 선 1.5dp, 선과 빈 간격 4dp다(규격 3, 값은 권장).
 */
@Composable
fun KkugiFoodPhoto(
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    state: KkugiFoodPhotoState = KkugiFoodPhotoState.Empty,
    radius: Dp = 12.dp,
    content: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(radius)
    if (state == KkugiFoodPhotoState.Photo && content != null) {
        // 최소 크기를 자식에게 넘겨서 이미지가 별도 크기 지정 없이 틀을 채우게 한다
        Box(
            modifier = modifier.size(size).clip(shape),
            propagateMinConstraints = true,
        ) {
            content()
        }
    } else {
        val frame = state.frame(KkugiTheme.colors)
        Box(
            modifier =
                modifier
                    .size(size)
                    .clip(shape)
                    .background(frame.background)
                    .drawBehind {
                        // 선이 틀 안쪽에 온전히 들어오도록 선 굵기의 절반만큼 안으로 들여서 그린다
                        val stroke = 1.5.dp.toPx()
                        val dash = 4.dp.toPx()
                        val half = stroke / 2f
                        drawRoundRect(
                            color = frame.stroke,
                            topLeft = Offset(half, half),
                            size = Size(this.size.width - stroke, this.size.height - stroke),
                            cornerRadius = CornerRadius(radius.toPx() - half),
                            style = Stroke(width = stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                        )
                    },
            contentAlignment = Alignment.Center,
        ) {
            KkugiIcon(frame.icon, contentDescription = null, size = 22.dp, tint = frame.iconTint)
        }
    }
}

private class FoodPhotoFrame(
    val background: Color,
    val stroke: Color,
    val icon: Int,
    val iconTint: Color,
)

private fun KkugiFoodPhotoState.frame(c: KkugiColors): FoodPhotoFrame =
    when (this) {
        KkugiFoodPhotoState.Photo, KkugiFoodPhotoState.Empty ->
            FoodPhotoFrame(Color.Transparent, c.strokeNeutralWeak, KkugiIcons.camera, c.fgNeutralSubtle)
        KkugiFoodPhotoState.Pending ->
            FoodPhotoFrame(c.bgBrandWeak, c.strokeBrandWeak, KkugiIcons.clock, c.fgBrand)
        KkugiFoodPhotoState.Recognized ->
            FoodPhotoFrame(c.bgInformativeWeak, c.strokeInformativeWeak, KkugiIcons.magnifyingglassSparkle, c.fgInformative)
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiFoodPhotoPreview() {
    KkugiTheme {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 왼쪽부터 사진(미리보기에서는 색 면으로 대신함), 빈 틀, 저장 대기, 인식 끝남, 48dp 틀
            KkugiFoodPhoto(state = KkugiFoodPhotoState.Photo) {
                Box(modifier = Modifier.background(KkugiTheme.colors.paletteGray600))
            }
            KkugiFoodPhoto(state = KkugiFoodPhotoState.Empty)
            KkugiFoodPhoto(state = KkugiFoodPhotoState.Pending)
            KkugiFoodPhoto(state = KkugiFoodPhotoState.Recognized)
            KkugiFoodPhoto(size = 48.dp, radius = 10.dp, state = KkugiFoodPhotoState.Empty)
        }
    }
}
