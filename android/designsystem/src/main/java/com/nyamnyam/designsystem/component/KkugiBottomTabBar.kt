package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 탭 아이콘 크기(규격 11) */
private val TAB_ICON_SIZE = 24.dp

/** 탭 아이콘과 이름 사이 간격(규격 11) */
private val TAB_ITEM_GAP = 2.dp

/**
 * 탭 항목 위 여백. 규격은 줄 위 6에 항목 위 2를 더한 8이다.
 * 위 6을 줄이 아닌 항목 안에 넣어 누르는 영역을 48dp 이상(53)으로 만든다. 눈에 보이는 위치는 같다.
 */
private val TAB_ITEM_TOP_PADDING = 8.dp

/** 탭 항목 아래 여백(규격 11) */
private val TAB_ITEM_BOTTOM_PADDING = 4.dp

/**
 * 하단 탭 바의 다섯 탭(규격 11). 폰 탭 루트 화면(홈, 식사, 운동, 성장, 마이)에만 둔다.
 * 선택된 탭은 `…Fill` 아이콘을 쓴다.
 */
enum class KkugiTab(
    val label: String,
    @DrawableRes internal val icon: Int,
    @DrawableRes internal val selectedIcon: Int,
) {
    Home("홈", KkugiIcons.house, KkugiIcons.houseFill),
    Meal("식사", KkugiIcons.forkSpoon, KkugiIcons.forkSpoonFill),
    Workout("운동", KkugiIcons.dumbbell, KkugiIcons.dumbbellFill),
    Growth("성장", KkugiIcons.leaf, KkugiIcons.leafFill),
    My("마이", KkugiIcons.person, KkugiIcons.personFill),
}

/**
 * 꾸기 하단 탭 바(`.tabbar`, 규격 11). 5칸 균등, 흰 배경, 위 테두리 1dp. 높이는 54이며(1 + 8 + 24 + 2 + 15 + 4)
 * 아래 제스처 바 자리 16은 앱 루트의 시스템 바 여백이 맡으므로 여기서 더하지 않는다.
 * 선택은 아이콘과 이름의 색·굵기로만 나타내고 누름 효과는 없다(규격 11). 예: `KkugiBottomTabBar(selected = tab, onSelect = { tab = it })`
 * 같은 탭을 다시 눌러도 [onSelect]가 불리므로 맨 위로 스크롤하는 동작에 쓸 수 있다.
 */
@Composable
fun KkugiBottomTabBar(
    selected: KkugiTab,
    onSelect: (KkugiTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().background(KkugiTheme.colors.bgLayerDefault)) {
        KkugiHairline()
        Row(modifier = Modifier.fillMaxWidth().selectableGroup()) {
            KkugiTab.entries.forEach { tab ->
                TabBarItem(
                    tab = tab,
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                )
            }
        }
    }
}

/** 탭 하나. 선택되면 이름이 Bold가 되고 아이콘과 이름이 `fgNeutral`, 아니면 `fgNeutralMuted` Regular다. */
@Composable
private fun RowScope.TabBarItem(
    tab: KkugiTab,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = KkugiTheme.colors
    val contentColor = if (selected) colors.fgNeutral else colors.fgNeutralMuted
    val labelStyle = if (selected) KkugiTheme.typography.t1.copy(fontWeight = FontWeight.Bold) else KkugiTheme.typography.t1
    // 눌림 표시를 직접 그리지 않으므로 물결(indication)은 끄고, 접근성 정보만 붙인다(Role.Tab, 선택 여부)
    val interactionSource = remember { MutableInteractionSource() }
    Column(
        modifier =
            Modifier
                .weight(1f)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Tab,
                    onClick = onClick,
                ).padding(top = TAB_ITEM_TOP_PADDING, bottom = TAB_ITEM_BOTTOM_PADDING),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TAB_ITEM_GAP),
    ) {
        KkugiIcon(
            icon = if (selected) tab.selectedIcon else tab.icon,
            contentDescription = null,
            size = TAB_ICON_SIZE,
            tint = contentColor,
        )
        Text(
            text = tab.label,
            color = contentColor,
            style = labelStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiBottomTabBarPreview() {
    KkugiTheme {
        var selected by remember { mutableStateOf(KkugiTab.Home) }
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            KkugiBottomTabBar(selected = selected, onSelect = { selected = it })
            KkugiBottomTabBar(selected = KkugiTab.Meal, onSelect = {})
            KkugiBottomTabBar(selected = KkugiTab.My, onSelect = {})
        }
    }
}
