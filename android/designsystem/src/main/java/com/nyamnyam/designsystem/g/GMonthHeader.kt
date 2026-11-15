package com.nyamnyam.designsystem.g

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * 달력 머리 `‹ 2026년 11월 ›`: 가운데 정렬, 이전 화살표, 연월, 다음 화살표 순이다.
 * 스트릭, 식사, 운동 일정 달력이 같은 자리에 같은 크기로 쓴다. 넘길 수 없는 쪽은 [canPrevious], [canNext]를 false로 해 흐리게 하고 누르지 못하게 한다.
 * 어느 달까지 넘길 수 있는지는 달력마다 다르므로 부르는 쪽이 정한다.
 */
@Composable
fun GMonthHeader(
    label: String,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    canPrevious: Boolean = true,
    canNext: Boolean = true,
) {
    Row(
        modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MONTH_HEADER_GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonthArrow("back", "이전 달", canPrevious, onPrevious)
        GText(
            label,
            Modifier.semantics { heading() },
            style = GTheme.typography.section,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MonthArrow("chev", "다음 달", canNext, onNext)
    }
}

@Composable
private fun MonthArrow(
    icon: String,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .size(MONTH_ARROW_SIZE)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        GIcon(icon, null, tint = if (enabled) GTheme.colors.text else GTheme.colors.disabled, size = 16.dp)
    }
}

private val MONTH_HEADER_GAP = 14.dp
private val MONTH_ARROW_SIZE = 30.dp
