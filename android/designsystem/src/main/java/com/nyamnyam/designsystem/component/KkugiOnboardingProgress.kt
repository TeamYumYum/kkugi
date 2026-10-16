package com.nyamnyam.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 진행 칸 하나의 높이(규격 13) */
private val SEGMENT_HEIGHT = 4.dp

/** 진행 칸 사이 간격(규격 13) */
private val SEGMENT_GAP = 4.dp

/** 진행 칸 모서리(규격 13). 높이와 같아 양끝이 둥글다 */
private val SEGMENT_RADIUS = 4.dp

/**
 * 온보딩 진행 막대(`.st-prog`, 규격 13). 앱바 바로 아래에 두며 [total]칸을 같은 너비로 나눈다.
 * 1~[step]칸(지난 칸과 현재 칸)은 `bgBrandSolid`(#FF6600 원색, 버튼만 #E14D00), 나머지는 `bgNeutralWeak`이다.
 * 현재 칸을 따로 표시하지 않는다. 위 4 · 좌우 16 여백을 스스로 가진다. 예: `KkugiOnboardingProgress(step = 2)`
 * 읽어 주는 말은 "단계 2/4"다. [step]이 범위를 벗어나면 0부터 [total] 사이로 맞춘다.
 */
@Composable
fun KkugiOnboardingProgress(
    step: Int,
    modifier: Modifier = Modifier,
    total: Int = 4,
) {
    val colors = KkugiTheme.colors
    val spacing = KkugiTheme.spacing
    val segments = total.coerceAtLeast(1)
    val filled = step.coerceIn(0, segments)
    val shape = RoundedCornerShape(SEGMENT_RADIUS)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = spacing.globalGutter, top = spacing.x1, end = spacing.globalGutter)
                .semantics(mergeDescendants = true) {
                    contentDescription = "단계 $filled/$segments"
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(
                            current = filled.toFloat(),
                            range = 0f..segments.toFloat(),
                            steps = segments - 1,
                        )
                },
        horizontalArrangement = Arrangement.spacedBy(SEGMENT_GAP),
    ) {
        repeat(segments) { index ->
            Box(
                modifier =
                    Modifier
                        .weight(1f)
                        .height(SEGMENT_HEIGHT)
                        .clip(shape)
                        .background(if (index < filled) colors.bgBrandSolid else colors.bgNeutralWeak),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiOnboardingProgressPreview() {
    KkugiTheme {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            KkugiOnboardingProgress(step = 1)
            KkugiOnboardingProgress(step = 2)
            KkugiOnboardingProgress(step = 3)
            KkugiOnboardingProgress(step = 4)
            KkugiOnboardingProgress(step = 2, total = 5)
        }
    }
}
