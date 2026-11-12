package com.nyamnyam.designsystem.g

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/**
 * Four destinations and an independent capture action from the G tab markup (`tab()`, `.tab`).
 * 높이 80, 잉크 바탕, 위 모서리 24, 안쪽 위 12·좌우 6, 항목은 `space-around`로 위쪽 정렬한다.
 * 항목은 최소 폭 48, 아이콘 22와 10px 600 라벨 사이 3, 비활성 #868E96·활성 흰색이다.
 * 가운데 촬영 버튼은 지름 54 파랑 원이며 `margin-top:-26`만큼 바 위로 올라온다.
 * 바깥 5 #F5F7FA 고리와 `0 10px 20px -8px rgba(46,109,180,.6)` 그림자를 그린다.
 * 바 위로 튀어나온 부분도 누를 수 있도록 바를 감싸는 쪽에서 자르지(clip) 않는다.
 */
@Composable
fun GBottomBar(
    selected: KkugiTab,
    onSelect: (KkugiTab) -> Unit,
    onCapture: () -> Unit,
    modifier: Modifier = Modifier,
    captureAvailable: Boolean = true,
) {
    val colors = GTheme.colors
    val radius = D.TAB_RADIUS.dp
    Row(
        modifier
            .fillMaxWidth()
            .height(GTheme.spacing.tabBarHeight)
            .background(colors.ink, RoundedCornerShape(topStart = radius, topEnd = radius))
            .selectableGroup()
            .padding(start = D.TAB_PADDING_H.dp, end = D.TAB_PADDING_H.dp, top = D.TAB_PADDING_TOP.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.Top,
    ) {
        listOf(KkugiTab.Home, KkugiTab.Meal, null, KkugiTab.Workout, KkugiTab.Growth).forEach { tab ->
            if (tab == null) {
                GCaptureButton(onCapture, captureAvailable)
            } else {
                val (icon, label) =
                    when (tab) {
                        KkugiTab.Home -> "home" to "홈"
                        KkugiTab.Meal -> "meal" to "식사"
                        KkugiTab.Workout -> "dumb" to "운동"
                        // 성장 칸은 시안 2판(안 A)의 badge 아이콘을 쓴다. KkugiTab.Growth가 든 leaf는 구 디자인 자산이라 G 아이콘 세트에 없다
                        else -> "badge" to "성장"
                    }
                val color = if (selected == tab) colors.surface else colors.muted
                Column(
                    Modifier
                        .widthIn(min = D.TAB_ITEM_MIN_WIDTH.dp)
                        .selectable(selected = selected == tab, role = Role.Tab, onClick = { onSelect(tab) }),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(D.TAB_ITEM_GAP.dp),
                ) {
                    GIcon(icon, null, tint = color)
                    GText(label, style = GTheme.typography.tabLabel, color = color)
                }
            }
        }
    }
}

@Composable
private fun GCaptureButton(
    onCapture: () -> Unit,
    captureAvailable: Boolean,
) {
    val colors = GTheme.colors
    val ring = colors.background
    val ringWidth = D.CAPTURE_RING.dp
    val lift = D.CAPTURE_LIFT.dp
    Box(
        Modifier
            // margin-top:-26: 자리는 54-26만 차지하고 원은 26 위로 올린다
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints)
                val liftPx = lift.roundToPx()
                layout(placeable.width, (placeable.height - liftPx).coerceAtLeast(0)) { placeable.place(0, -liftPx) }
            }.size(D.CAPTURE_SIZE.dp)
            .gCssShadow(
                CircleShape,
                GCssShadow(
                    y = D.CAPTURE_SHADOW_Y.dp,
                    blur = D.CAPTURE_SHADOW_BLUR.dp,
                    spread = D.CAPTURE_SHADOW_SPREAD.dp,
                    color = colors.captureShadow,
                ),
            )
            // box-shadow 0 0 0 5px #F5F7FA: 흐림 없는 바깥 고리. 위에 쓴 그림자보다 위에 그린다
            .drawBehind { drawCircle(ring, radius = size.minDimension / 2 + ringWidth.toPx()) }
            .clip(CircleShape)
            .background(if (captureAvailable) colors.primary else colors.disabled)
            .clickable(role = Role.Button, onClick = onCapture)
            .semantics { if (!captureAvailable) stateDescription = "사용할 수 없음, 인터넷 연결 필요" },
        contentAlignment = Alignment.Center,
    ) {
        GIcon("cam", "식사 촬영", tint = colors.surface, size = D.CAPTURE_ICON.dp)
    }
}
