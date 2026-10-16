package com.nyamnyam.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 꾸기 목록 줄(규격 2). 왼쪽 [prefix], 가운데 [title]과 [detail], 오른쪽 [suffix]와 화살표로 이루어지고 줄 사이 구분선은 없다.
 * 높이는 안쪽 여백(좌우 16, 위아래 12)과 내용이 정한다. 제목만 있으면 46dp다.
 *
 * - [prefix]: 크기 22dp 아이콘을 넘긴다. 예: `{ KkugiIcon(KkugiIcons.bell, contentDescription = null, size = 22.dp) }`.
 *   아이콘 색은 기본 글자색이 입혀진다.
 * - [suffix]: 값 글자(`Text`는 t5 `fgNeutralSubtle`로 나온다)나 18dp 아이콘, 스위치·체크박스·라디오 표시를 넘긴다.
 * - [showChevron]이 true면 가장 오른쪽에 오른쪽 화살표(18dp)를 붙인다.
 * - [onClick]이 있으면 줄 전체가 눌리고, 눌린 동안 좌우 6dp 안쪽에 둥근 회색 면이 나온다. 없으면 눌림 표시도 없다.
 * - [enabled]가 false면 글자와 아이콘이 `fgDisabled`로 바뀌고 눌리지 않는다. [suffix]의 스위치 등은 같은 값을 따로 넘긴다.
 *
 * 스위치·체크박스·라디오를 [suffix]로 둘 때는 줄 전체가 눌림과 접근성 상태를 맡는다. 표시 전용으로 만들어(`onCheckedChange = null`,
 * `onClick = null`, `pressFeedback = false`) 넘기고, 켜고 끄는 일은 [onClick]에서 한다.
 * 이때 [checked]에 현재 상태를, [role]에 `Role.Switch`·`Role.Checkbox`·`Role.RadioButton`을 넘기면 TalkBack이 켜짐·선택 상태를 읽는다.
 * 예: `KkugiListItem("식사 알림", checked = on, role = Role.Switch, onClick = { on = !on }, suffix = { KkugiSwitch(on, onCheckedChange = null) })`
 */
@Composable
fun KkugiListItem(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    prefix: (@Composable () -> Unit)? = null,
    suffix: (@Composable () -> Unit)? = null,
    showChevron: Boolean = false,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    role: Role = Role.Button,
    checked: Boolean? = null,
) {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    val interactive = onClick != null && enabled
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val focused = interactionSource.collectIsFocusedAsState()
    // 투명으로 바뀔 때 검정을 거치지 않도록 눌림 면의 알파 0을 쓴다
    val highlight =
        animateColorAsState(
            targetValue = if (pressed && interactive) colors.bgTransparentPressed else colors.bgTransparentPressed.copy(alpha = 0f),
            animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
            label = "listItemPressed",
        )
    val titleColor = if (enabled) colors.fgNeutral else colors.fgDisabled
    // 설명은 문장일 수 있어 결정 2에 따라 fg-neutral-muted로 쓴다
    val detailColor = if (enabled) colors.fgNeutralMuted else colors.fgDisabled
    val prefixColor = if (enabled) colors.fgNeutral else colors.fgDisabled
    val suffixColor = if (enabled) colors.fgNeutralSubtle else colors.fgDisabled
    val clickModifier =
        when {
            onClick == null -> Modifier
            checked != null && role == Role.RadioButton ->
                Modifier.selectable(
                    selected = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = role,
                    onClick = onClick,
                )
            checked != null ->
                Modifier.toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = role,
                    onValueChange = { onClick() },
                )
            else ->
                Modifier.clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = role,
                    onClick = onClick,
                )
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .listItemFeedback(highlight, focused, colors.strokeFocusRing)
                .then(clickModifier)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (prefix != null) {
            Box(
                modifier = Modifier.padding(end = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides prefixColor) {
                    prefix()
                }
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(text = title, style = typography.t5, color = titleColor)
            if (detail != null) {
                Text(text = detail, style = typography.t3, color = detailColor)
            }
        }
        if (suffix != null || showChevron) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (suffix != null) {
                    CompositionLocalProvider(LocalContentColor provides suffixColor) {
                        ProvideTextStyle(typography.t5) {
                            suffix()
                        }
                    }
                }
                if (showChevron) {
                    KkugiIcon(KkugiIcons.chevronRight, contentDescription = null, size = 18.dp, tint = suffixColor)
                }
            }
        }
    }
}

/**
 * 꾸기 목록 머리글(규격 2). 묶음 위에 두는 소제목이다. 높이는 35dp.
 * [trailing]에는 오른쪽 끝에 놓을 작은 글자나 버튼을 넘긴다(예: 수정).
 */
@Composable
fun KkugiListHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            modifier = Modifier.weight(1f).semantics { heading() },
            style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Bold),
            color = KkugiTheme.colors.fgNeutral,
        )
        trailing?.invoke()
    }
}

/**
 * 목록 줄의 눌림 면과 포커스 링을 그린다.
 * 눌림 면은 좌우 6dp 안쪽에 반경 10dp다(규격 2). 포커스 링은 SEED의 안쪽 링(규격 18)을 따라 눌림 면 안쪽 2dp에 그린다.
 * 상태는 그리는 단계에서 읽어서 눌릴 때마다 줄 전체가 다시 구성되지 않는다.
 */
private fun Modifier.listItemFeedback(
    highlight: State<Color>,
    focused: State<Boolean>,
    ringColor: Color,
): Modifier =
    drawWithContent {
        val inset = 6.dp.toPx()
        val radius = 10.dp.toPx()
        val highlightColor = highlight.value
        if (highlightColor.alpha > 0f) {
            drawRoundRect(
                color = highlightColor,
                topLeft = Offset(inset, 0f),
                size = Size(size.width - inset * 2, size.height),
                cornerRadius = CornerRadius(radius),
            )
        }
        drawContent()
        if (focused.value) {
            // 눌림 면 안쪽 2dp 자리에 선 굵기(2dp)의 절반을 더한 3dp가 선의 가운데다
            val ringOffset = 3.dp.toPx()
            drawRoundRect(
                color = ringColor,
                topLeft = Offset(inset + ringOffset, ringOffset),
                size = Size(size.width - (inset + ringOffset) * 2, size.height - ringOffset * 2),
                cornerRadius = CornerRadius(radius - ringOffset),
                style = Stroke(width = 2.dp.toPx()),
            )
        }
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiListItemPreview() {
    KkugiTheme {
        var notificationOn by remember { mutableStateOf(true) }
        var checked by remember { mutableStateOf(true) }
        Column {
            KkugiListHeader(
                text = "설정",
                trailing = {
                    Text(text = "수정", style = KkugiTheme.typography.t4, color = KkugiTheme.colors.fgNeutralSubtle)
                },
            )
            KkugiListItem(
                title = "알림",
                detail = "식사 시간에 알려 드려요",
                prefix = { KkugiIcon(KkugiIcons.bell, contentDescription = null, size = 22.dp) },
                suffix = { KkugiSwitch(checked = notificationOn, onCheckedChange = null) },
                onClick = { notificationOn = !notificationOn },
                role = Role.Switch,
            )
            KkugiListItem(
                title = "프로필",
                prefix = { KkugiIcon(KkugiIcons.person, contentDescription = null, size = 22.dp) },
                showChevron = true,
                onClick = {},
            )
            KkugiListItem(
                title = "목표 칼로리",
                suffix = { Text("2,100kcal") },
                showChevron = true,
                onClick = {},
            )
            KkugiListItem(
                title = "체크 줄",
                suffix = { KkugiCheckbox(checked = checked, onCheckedChange = null, pressFeedback = false) },
                onClick = { checked = !checked },
                role = Role.Checkbox,
            )
            KkugiListItem(
                title = "활동량 보통",
                detail = "하루 30분 정도 움직여요",
                suffix = { KkugiRadio(selected = true, onClick = null, pressFeedback = false) },
                onClick = {},
                role = Role.RadioButton,
            )
            KkugiListItem(
                title = "눌리지 않는 줄",
                detail = "비활성",
                prefix = { KkugiIcon(KkugiIcons.lockFill, contentDescription = null, size = 22.dp) },
                suffix = { Text("값") },
                showChevron = true,
                onClick = {},
                enabled = false,
            )
        }
    }
}
