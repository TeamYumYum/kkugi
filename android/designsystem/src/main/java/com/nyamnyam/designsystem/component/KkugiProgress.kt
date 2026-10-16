package com.nyamnyam.designsystem.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.tabularNumbers

/** 칼로리 누적 막대의 높이(규격 14 `.stack-bar`) */
private val STACKED_BAR_HEIGHT = 10.dp

/** 누적 막대 조각 사이 간격(규격 14) */
private val STACKED_BAR_GAP = 2.dp

/** 진행 막대 두께(규격 14). `lg` 12는 화면에서 쓰지 않아 만들지 않았다. */
enum class KkugiProgressBarHeight(
    internal val thickness: Dp,
) {
    /** 6. 영양소 막대(홈, 식사 확인·상세·삭제, 스트릭) */
    Small(6.dp),

    /** 8. 기본. 식사 목록과 균형 코칭의 칼로리 막대 */
    Medium(8.dp),
}

/**
 * 꾸기 진행 막대(규격 14 `.bar`). 트랙 위에 채움이 왼쪽부터 차고 두 끝이 모두 둥글다.
 * [progress]는 0~1로 잘라서 쓴다. 목표를 넘겼을 때의 색은 규격에 없어 100%에서 멈춘다(확인 필요 3).
 * 값이 바뀌면 [KkugiMotion.D6] 동안 부드럽게 움직인다. 가로는 기본으로 꽉 채운다.
 * 영양소 막대는 [color]와 [trackColor]에 `nutrientCarb`와 `nutrientCarbTrack`처럼 영양소 색을 넘긴다.
 */
@Composable
fun KkugiProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: KkugiProgressBarHeight = KkugiProgressBarHeight.Medium,
    color: Color = KkugiTheme.colors.bgBrandSolid,
    trackColor: Color = KkugiTheme.colors.bgNeutralWeak,
) {
    val target = progress.toFraction()
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(KkugiMotion.D6, easing = KkugiMotion.easing),
        label = "progressBar",
    )
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height.thickness)
                .clip(CircleShape)
                .background(trackColor)
                .progressInfo(target)
                .drawBehind {
                    val fillWidth = size.width * animated
                    if (fillWidth > 0f) {
                        // 채움 양끝도 둥글다. 아주 짧을 때는 반경이 너비에 맞춰 줄어든다
                        drawRoundRect(
                            color = color,
                            size = Size(fillWidth, size.height),
                            cornerRadius = CornerRadius(size.height / 2f),
                        )
                    }
                },
    )
}

/**
 * 꾸기 누적 막대(규격 14 `.stack-bar`). 홈 칼로리처럼 한 막대에 여러 조각을 이어 붙인다.
 * [segments]는 (전체 중 차지하는 비율 0~1, 색) 쌍이다. 조각 사이는 2dp 띄우고 조각 자체는 모서리가 없으며,
 * 바깥 틀만 둥글게 잘라서 오른쪽 끝이 각져 보이지 않는다. 비율의 합은 1로 잘라서 쓴다. 빈 목록이면 트랙만 나온다.
 * 높이는 10dp 하나다.
 */
@Composable
fun KkugiStackedBar(
    segments: List<Pair<Float, Color>>,
    modifier: Modifier = Modifier,
) {
    val total = segments.fold(0f) { sum, segment -> sum + segment.first.toFraction() }.coerceAtMost(1f)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(STACKED_BAR_HEIGHT)
                .clip(CircleShape)
                .background(KkugiTheme.colors.bgNeutralWeak)
                .progressInfo(total)
                .drawBehind {
                    val gap = STACKED_BAR_GAP.toPx()
                    var consumed = 0f
                    var drawn = 0
                    segments.forEach { (fraction, segmentColor) ->
                        val share = fraction.toFraction().coerceAtMost(1f - consumed)
                        if (share > 0f) {
                            val left = consumed * size.width + gap * drawn
                            val right = minOf(size.width, (consumed + share) * size.width + gap * drawn)
                            if (right > left) {
                                drawRect(
                                    color = segmentColor,
                                    topLeft = Offset(left, 0f),
                                    size = Size(right - left, size.height),
                                )
                            }
                            consumed += share
                            drawn++
                        }
                    }
                },
    )
}

/**
 * 꾸기 진행 링(규격 14 `ring`). 12시 방향에서 시계 방향으로 차고 끝이 둥글다. 원 지름은 [size]이고 선은 안쪽으로 [strokeWidth]만큼 그린다.
 * [progress]는 0~1로 잘라서 쓰고 값이 바뀌면 [KkugiMotion.D6] 동안 움직인다.
 * [content]는 링 안 가운데에 놓인다(남은 칼로리 글자, 휴식 타이머). 안의 글자도 접근성에서 함께 읽힌다.
 */
@Composable
fun KkugiProgressRing(
    progress: Float,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    strokeWidth: Dp = 14.dp,
    color: Color = KkugiTheme.colors.bgBrandSolid,
    trackColor: Color = KkugiTheme.colors.bgNeutralWeak,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val target = progress.toFraction()
    val animated by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(KkugiMotion.D6, easing = KkugiMotion.easing),
        label = "progressRing",
    )
    Box(
        modifier =
            modifier
                .size(size)
                .progressInfo(target)
                .drawBehind {
                    // 반지름 = (크기 - 두께) / 2. 선의 가운데가 이 반지름 위에 놓인다
                    val stroke = strokeWidth.toPx()
                    val diameter = this.size.minDimension - stroke
                    drawCircle(color = trackColor, radius = diameter / 2f, style = Stroke(width = stroke))
                    if (animated > 0f) {
                        drawArc(
                            color = color,
                            startAngle = -90f,
                            sweepAngle = 360f * animated,
                            useCenter = false,
                            topLeft = Offset(stroke / 2f, stroke / 2f),
                            size = Size(diameter, diameter),
                            style = Stroke(width = stroke, cap = StrokeCap.Round),
                        )
                    }
                },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

// 0~1로 자른다. 숫자가 아닌 값(NaN)은 0으로 본다
private fun Float.toFraction(): Float = if (isNaN()) 0f else coerceIn(0f, 1f)

// 진행 정도를 접근성에 알린다(0~1). 자식 글자는 함께 읽히도록 합친다
private fun Modifier.progressInfo(progress: Float): Modifier =
    semantics(mergeDescendants = true) {
        progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f)
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiProgressPreview() {
    KkugiTheme {
        val colors = KkugiTheme.colors
        val typography = KkugiTheme.typography
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            KkugiProgressBar(progress = 0.6f)
            KkugiProgressBar(progress = 0.4f, height = KkugiProgressBarHeight.Small)
            KkugiProgressBar(
                progress = 0.55f,
                height = KkugiProgressBarHeight.Small,
                color = colors.nutrientCarb,
                trackColor = colors.nutrientCarbTrack,
            )
            KkugiProgressBar(progress = 0f)
            KkugiProgressBar(progress = 1.4f)
            // 홈 칼로리: 먹은 양 하나, 식사 저장: 이미 먹은 양과 이번 식사
            KkugiStackedBar(segments = listOf(0.61f to colors.bgBrandSolid))
            KkugiStackedBar(segments = listOf(0.4f to colors.strokeBrandWeak, 0.21f to colors.bgBrandSolid))
            KkugiStackedBar(segments = emptyList())
            KkugiProgressRing(progress = 0.7f) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(text = "남았어요", style = typography.t2, color = colors.fgNeutralSubtle)
                    Text(
                        text = "1,232",
                        style = typography.t9.copy(fontWeight = FontWeight.Bold).tabularNumbers(),
                        color = colors.fgNeutral,
                    )
                    Text(text = "kcal", style = typography.t2, color = colors.fgNeutralSubtle)
                }
            }
        }
    }
}
