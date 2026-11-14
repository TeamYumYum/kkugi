package com.nyamnyam.designsystem.g

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.component.KkugiTab
import com.nyamnyam.core.designsystem.KkugiGColorTokens as C
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/** 탭 루트의 스크롤 끝에 더할 여백. 탭 바가 없는 화면에서는 0이다. */
val LocalGTabBarInset = staticCompositionLocalOf { 0.dp }

/**
 * E05의 가운데 떠 있는 네 탭 알약. 촬영은 식사 탭에서 시작한다.
 * 높이 62, 좌우 여백 44, 아래 여백 22이며 선택한 탭 뒤에 잉크색 8% 강조를 그린다.
 * 호출부는 아래에 겹쳐 놓으며, 스크롤 화면에는 [LocalGTabBarInset]으로 여백을 전달한다.
 */
@Composable
fun GBottomBar(
    selected: KkugiTab,
    onSelect: (KkugiTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = GTheme.colors
    Row(
        modifier
            .padding(horizontal = GTheme.spacing.tabBarMarginHorizontal)
            .padding(bottom = GTheme.spacing.tabBarMarginBottom)
            .fillMaxWidth()
            .height(GTheme.spacing.tabBarHeight)
            .gCssShadow(
                CircleShape,
                GCssShadow(
                    y = D.TAB_SHADOW_Y.dp,
                    blur = D.TAB_SHADOW_BLUR.dp,
                    spread = D.TAB_SHADOW_SPREAD.dp,
                    color = colors.ink.copy(alpha = C.TAB_SHADOW_ALPHA),
                ),
            ).clip(CircleShape)
            .background(colors.surface.copy(alpha = C.TAB_SURFACE_ALPHA))
            .border(GTheme.spacing.hairline, colors.surface, CircleShape)
            .selectableGroup()
            .padding(horizontal = D.TAB_PADDING_H.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(KkugiTab.Home, KkugiTab.Meal, KkugiTab.Workout, KkugiTab.Growth).forEach { tab ->
            val (icon, label) =
                when (tab) {
                    KkugiTab.Home -> "home" to "홈"
                    KkugiTab.Meal -> "meal" to "식사"
                    KkugiTab.Workout -> "dumb" to "운동"
                    else -> "badge" to "성장"
                }
            val isSelected = selected == tab
            val color = if (isSelected) colors.ink else colors.muted
            Column(
                Modifier
                    .weight(1f)
                    .widthIn(min = D.TAB_ITEM_MIN_WIDTH.dp)
                    .height(D.TAB_ITEM_HEIGHT.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) colors.ink.copy(alpha = C.TAB_SELECTED_ALPHA) else colors.transparent)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onSelect(tab) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(D.TAB_ITEM_GAP.dp, Alignment.CenterVertically),
            ) {
                GIcon(icon, null, tint = color)
                GText(label, style = GTheme.typography.tabLabel, color = color)
            }
        }
    }
}
