package com.nyamnyam.designsystem.component

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme

// 규격 15: 띠가 한 번 지나가는 데 1.5초
private const val SHIMMER_DURATION_MILLIS = 1500

// 규격 15: 그라데이션에서 밝은 부분은 가운데 46~54%다
private const val SHIMMER_BAND_START = 0.46f
private const val SHIMMER_BAND_END = 0.54f

/**
 * 꾸기 스켈레톤(규격 15). 불러오는 동안 내용 자리를 회색 면으로 잡고, 밝은 띠가 왼쪽에서 오른쪽으로 계속 지나간다.
 * 크기는 [modifier]로 정한다(예: `Modifier.size(width = 64.dp, height = 22.dp)`). 모서리 [shape]은 화면마다 달라서
 * 글자 줄은 6dp, 칩 모양은 `CircleShape`, 기본은 8dp다.
 * 여러 개를 한 화면에 쓰므로 접근성에서는 숨긴다. 불러오는 중이라는 안내는 화면에서 한 번만 따로 준다.
 */
@Composable
fun KkugiSkeleton(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val colors = KkugiTheme.colors
    val shimmer = colors.skeletonShimmer
    // 투명 자리에는 같은 색의 알파 0을 써서 흰색으로 번질 때 회색빛이 끼지 않게 한다
    val clear = shimmer.copy(alpha = 0f)
    val transition = rememberInfiniteTransition(label = "skeleton")
    // 띠의 너비는 면 너비와 같고, 위치는 -100%에서 +100%까지 움직인다
    val offset by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec =
            infiniteRepeatable(
                animation = tween(durationMillis = SHIMMER_DURATION_MILLIS, easing = KkugiMotion.easing),
                repeatMode = RepeatMode.Restart,
            ),
        label = "skeletonShimmer",
    )
    Spacer(
        modifier =
            modifier
                .clearAndSetSemantics {}
                .clip(shape)
                .background(colors.bgNeutralWeak)
                .drawBehind {
                    val startX = offset * size.width
                    drawRect(
                        brush =
                            Brush.horizontalGradient(
                                0f to clear,
                                SHIMMER_BAND_START to shimmer,
                                SHIMMER_BAND_END to shimmer,
                                1f to clear,
                                startX = startX,
                                endX = startX + size.width,
                            ),
                    )
                },
    )
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSkeletonPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 식사 인식 중 화면: 칩 모양 세 개와 글자 줄
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiSkeleton(modifier = Modifier.size(width = 84.dp, height = 34.dp), shape = CircleShape)
                KkugiSkeleton(modifier = Modifier.size(width = 104.dp, height = 34.dp), shape = CircleShape)
                KkugiSkeleton(modifier = Modifier.size(width = 92.dp, height = 34.dp), shape = CircleShape)
            }
            KkugiSkeleton(
                modifier = Modifier.fillMaxWidth(0.46f).height(16.dp),
                shape = RoundedCornerShape(6.dp),
            )
            KkugiSkeleton(modifier = Modifier.width(64.dp).height(22.dp), shape = RoundedCornerShape(6.dp))
            KkugiSkeleton(modifier = Modifier.fillMaxWidth().height(56.dp))
        }
    }
}
