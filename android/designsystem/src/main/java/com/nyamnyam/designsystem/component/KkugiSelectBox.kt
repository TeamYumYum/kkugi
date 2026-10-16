package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 꾸기 선택 상자. 설명이 붙은 선택지 중 하나를 고를 때 쓴다(온보딩 건강 목표). 규격 3의 ob-goal 모양이다.
 * 왼쪽에 아이콘 원, 가운데에 제목과 설명, 오른쪽에 라디오 표시가 있다. 선택하면 테두리가 2dp로 굵고 진해지며 아이콘 원이 주황으로 바뀐다.
 *
 * 가로를 모두 채우므로 목록으로 쓸 때는 세로 간격 10dp, 좌우 16dp를 주고 `Modifier.selectableGroup()`이 붙은 `Column`에 담는다.
 * 눌렀을 때는 상자 모양은 그대로이고 안쪽 내용만 살짝 작아진다. 비활성이면 글자가 흐려지고 눌리지 않는다.
 */
@Composable
fun KkugiSelectBox(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
) {
    val colors = KkugiTheme.colors
    val shape = RoundedCornerShape(KkugiRadius.r3)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val background by animateColorAsState(
        targetValue = if (pressed) colors.bgTransparentPressed else Color.Transparent,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "selectBoxBackground",
    )
    val outline = selectOutline(selected, enabled, selectedColor = colors.strokeNeutralContrast)
    val textColor = if (enabled) colors.fgNeutral else colors.fgDisabled
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .focusRing(interactionSource, shape)
                .clip(shape)
                .background(background, shape)
                .border(outline.width, outline.color, shape)
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                ).padding(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().pressScale(interactionSource, enabled),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon?.let {
                SelectIconCircle(
                    icon = it,
                    selected = selected,
                    enabled = enabled,
                    unselectedTint = colors.fgNeutral,
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    color = textColor,
                    style = KkugiTheme.typography.t5.copy(fontWeight = FontWeight.Medium),
                )
                description?.let {
                    Text(
                        text = it,
                        color = if (enabled) colors.fgNeutralMuted else colors.fgDisabled,
                        style = KkugiTheme.typography.t3,
                    )
                }
            }
            KkugiRadioMark(selected = selected, size = KkugiMarkSize.Large, enabled = enabled)
        }
    }
}

/**
 * 꾸기 선택 카드. 아이콘이 의미를 더하는 짧은 선택지를 여러 개 고를 때 쓴다(온보딩 운동 장소: 헬스장, 홈트, 러닝).
 * 화면 설계 ob-activity의 `.st-place` 모양이다. 위에 아이콘 원, 아래에 이름이 세로로 놓이고 선택하면 주황 테두리 2dp와
 * 오른쪽 위 체크가 나타난다. 가로를 모두 채우므로 3칸이면 `Row`에서 각 카드에 `Modifier.weight(1f)`를 주고 간격은 8dp로 둔다.
 * 여러 개를 고르므로 체크박스로 읽히고, 누를 때마다 [onClick]에서 선택 여부를 뒤집는다.
 */
@Composable
fun KkugiSelectCard(
    text: String,
    @DrawableRes icon: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = KkugiTheme.colors
    val shape = RoundedCornerShape(KkugiRadius.r3)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressedOverlay by animateColorAsState(
        targetValue = if (pressed) colors.bgTransparentPressed else Color.Transparent,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "selectCardBackground",
    )
    val outline = selectOutline(selected, enabled, selectedColor = colors.strokeBrandSolid)
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .focusRing(interactionSource, shape)
                .clip(shape)
                .background(colors.bgLayerDefault, shape)
                .background(pressedOverlay, shape)
                .border(outline.width, outline.color, shape)
                .toggleable(
                    value = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = { onClick() },
                ),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, top = 16.dp, end = 8.dp, bottom = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SelectIconCircle(
                icon = icon,
                selected = selected,
                enabled = enabled,
                unselectedTint = colors.fgNeutralMuted,
            )
            Text(
                text = text,
                color = if (enabled) colors.fgNeutral else colors.fgDisabled,
                style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            KkugiIcon(
                icon = KkugiIcons.checkmarkFat,
                contentDescription = null,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp),
                size = 16.dp,
                tint = if (enabled) colors.fgBrand else colors.fgDisabled,
            )
        }
    }
}

/** 지금 상태의 테두리 굵기와 색. 비활성이면 선택돼도 색은 약한 회색으로 두고 굵기만 선택 상태를 따른다(규격 3). */
private class SelectOutline(
    val width: Dp,
    val color: Color,
)

/** 테두리는 안쪽으로 그려지고 안쪽 여백은 그대로라 굵기가 바뀌어도 내용은 움직이지 않는다. 전환은 100ms easing(규격 0) */
@Composable
private fun selectOutline(
    selected: Boolean,
    enabled: Boolean,
    selectedColor: Color,
): SelectOutline {
    val colors = KkugiTheme.colors
    val width by animateDpAsState(
        targetValue = if (selected) 2.dp else 1.dp,
        animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.easing),
        label = "selectOutlineWidth",
    )
    val color by animateColorAsState(
        targetValue = if (selected && enabled) selectedColor else colors.strokeNeutralWeak,
        animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.easing),
        label = "selectOutlineColor",
    )
    return SelectOutline(width, color)
}

/** 44dp 원 안에 22dp 아이콘. 선택하면 연한 주황 원에 주황 아이콘이 된다. 선택 상자와 선택 카드가 함께 쓴다. */
@Composable
private fun SelectIconCircle(
    @DrawableRes icon: Int,
    selected: Boolean,
    enabled: Boolean,
    unselectedTint: Color,
) {
    val colors = KkugiTheme.colors
    val circle by animateColorAsState(
        targetValue = if (selected && enabled) colors.bgBrandWeak else colors.bgNeutralWeak,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "selectIconCircle",
    )
    val tint by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.fgDisabled
                selected -> colors.fgBrand
                else -> unselectedTint
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "selectIconTint",
    )
    Box(
        modifier = Modifier.size(44.dp).background(circle, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        KkugiIcon(icon = icon, contentDescription = null, size = 22.dp, tint = tint)
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSelectBoxPreview() {
    KkugiTheme {
        var selectedIndex by remember { mutableIntStateOf(0) }
        val goals =
            listOf(
                Triple("체중 감량", "먹는 양을 조절해 천천히 빼요", KkugiIcons.flame),
                Triple("체중 유지", "지금 몸무게를 지켜요", KkugiIcons.leaf),
                Triple("근육 늘리기", "단백질과 운동으로 키워요", KkugiIcons.dumbbell),
            )
        Column(
            modifier = Modifier.selectableGroup().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            goals.forEachIndexed { index, (title, description, icon) ->
                KkugiSelectBox(
                    title = title,
                    description = description,
                    icon = icon,
                    selected = index == selectedIndex,
                    onClick = { selectedIndex = index },
                )
            }
            KkugiSelectBox(
                title = "비활성",
                description = "누를 수 없어요",
                icon = KkugiIcons.lockFill,
                selected = false,
                onClick = {},
                enabled = false,
            )
            KkugiSelectBox(
                title = "비활성 선택",
                selected = true,
                onClick = {},
                enabled = false,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiSelectCardPreview() {
    KkugiTheme {
        var checked by remember { mutableStateOf(setOf(0, 2)) }
        val places =
            listOf(
                "헬스장" to KkugiIcons.dumbbell,
                "홈트" to KkugiIcons.house,
                "러닝" to KkugiIcons.figureRun,
            )
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                places.forEachIndexed { index, (name, icon) ->
                    KkugiSelectCard(
                        text = name,
                        icon = icon,
                        selected = index in checked,
                        onClick = { checked = if (index in checked) checked - index else checked + index },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiSelectCard(
                    text = "비활성",
                    icon = KkugiIcons.house,
                    selected = false,
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    enabled = false,
                )
                KkugiSelectCard(
                    text = "비활성 선택",
                    icon = KkugiIcons.dumbbell,
                    selected = true,
                    onClick = {},
                    modifier = Modifier.weight(1f),
                    enabled = false,
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}
