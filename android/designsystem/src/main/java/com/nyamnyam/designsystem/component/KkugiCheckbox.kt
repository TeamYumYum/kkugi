package com.nyamnyam.designsystem.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 체크박스와 라디오 표시의 크기(규격 4·5절). [KkugiCheckboxMark], [KkugiRadioMark]가 함께 쓴다.
 * 체크박스는 [Medium] 20·[Large] 24, 라디오도 [Medium] 20·[Large] 24다.
 */
enum class KkugiMarkSize {
    /** 20. 체크박스의 기본 크기. 라디오는 웹에서 쓴다 */
    Medium,

    /** 24. 라디오의 기본 크기(폰 셀렉트박스·목록 오른쪽) */
    Large,
}

/**
 * 꾸기 체크박스 표시(규격 4절). 누를 수 없는 그림이다.
 * 줄 전체가 눌리는 목록에서 줄이 눌림을 처리할 때 목록 오른쪽·앞에 놓는다. 직접 눌리는 체크박스는 [KkugiCheckbox]를 쓴다.
 * [checked]면 주황 채움에 흰 체크, 아니면 회색 테두리만 보인다. [enabled]가 false면 회색 면에 흐린 체크다.
 */
@Composable
fun KkugiCheckboxMark(
    checked: Boolean,
    modifier: Modifier = Modifier,
    size: KkugiMarkSize = KkugiMarkSize.Medium,
    enabled: Boolean = true,
) {
    CheckboxMarkImpl(
        checked = checked,
        size = size,
        enabled = enabled,
        pressed = false,
        modifier = modifier,
    )
}

/**
 * 꾸기 체크박스. 목록 안에서 여러 개를 고를 때 쓴다(운동 목록 오른쪽, 주간 코칭 목록 앞).
 * 보이는 크기는 20dp여도 누르는 영역은 48dp로 넓어진다(규격 7.2).
 * [onCheckedChange]가 null이면 표시만 한다. 줄 전체를 누르는 목록처럼 줄이 눌림과 접근성 상태를 맡을 때 쓴다.
 * [pressFeedback]이 false면 누를 때 작아지지 않는다. 목록 앞뒤에 놓을 때 끈다(규격 4절·10절).
 */
@Composable
fun KkugiCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    size: KkugiMarkSize = KkugiMarkSize.Medium,
    enabled: Boolean = true,
    pressFeedback: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val interactiveModifier =
        if (onCheckedChange != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .toggleable(
                    value = checked,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Checkbox,
                    onValueChange = onCheckedChange,
                )
        } else {
            Modifier
        }
    Box(
        modifier = modifier.then(interactiveModifier),
        contentAlignment = Alignment.Center,
    ) {
        CheckboxMarkImpl(
            checked = checked,
            size = size,
            enabled = enabled,
            pressed = pressed,
            modifier =
                Modifier
                    .focusRing(interactionSource, RoundedCornerShape(4.dp))
                    .pressScale(interactionSource, enabled && pressFeedback),
        )
    }
}

@Composable
private fun CheckboxMarkImpl(
    checked: Boolean,
    size: KkugiMarkSize,
    enabled: Boolean,
    pressed: Boolean,
    modifier: Modifier,
) {
    val colors = KkugiTheme.colors
    val shape = RoundedCornerShape(KkugiRadius.r1)
    val fill by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.bgDisabled
                checked && pressed -> colors.bgBrandSolidPressed
                checked -> colors.bgBrandSolid
                pressed -> colors.bgTransparentPressed
                // 투명으로 바뀔 때 검정을 거치지 않도록 주황의 알파 0을 쓴다
                else -> colors.bgBrandSolid.copy(alpha = 0f)
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "checkboxFill",
    )
    val borderColor by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.strokeNeutralMuted
                // 체크되면 테두리가 없다. 회색의 알파 0으로 부드럽게 사라지게 한다
                checked -> colors.strokeNeutralWeak.copy(alpha = 0f)
                else -> colors.strokeNeutralWeak
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "checkboxBorder",
    )
    val checkAlpha by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "checkboxCheck",
    )
    Box(
        modifier = modifier.size(size.checkboxSize()).background(fill, shape).border(1.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        KkugiIcon(
            icon = KkugiIcons.checkmarkFat,
            contentDescription = null,
            modifier = Modifier.graphicsLayer { alpha = checkAlpha },
            size = size.checkIconSize(),
            tint = if (enabled) colors.staticWhite else colors.fgDisabled,
        )
    }
}

private fun KkugiMarkSize.checkboxSize(): Dp =
    when (this) {
        KkugiMarkSize.Medium -> 20.dp
        KkugiMarkSize.Large -> 24.dp
    }

private fun KkugiMarkSize.checkIconSize(): Dp =
    when (this) {
        KkugiMarkSize.Medium -> 12.dp
        KkugiMarkSize.Large -> 14.dp
    }

@Preview(showBackground = true)
@Composable
private fun KkugiCheckboxPreview() {
    var checked by remember { mutableStateOf(true) }

    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.x4),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        ) {
            CheckboxMarkRow(KkugiMarkSize.Medium)
            CheckboxMarkRow(KkugiMarkSize.Large)
            Row(
                horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KkugiCheckbox(checked = checked, onCheckedChange = { checked = it })
                KkugiCheckbox(checked = checked, onCheckedChange = { checked = it }, pressFeedback = false)
                KkugiCheckbox(checked = checked, onCheckedChange = null)
            }
        }
    }
}

// 왼쪽부터 미체크, 체크, 비활성 미체크, 비활성 체크
@Composable
private fun CheckboxMarkRow(size: KkugiMarkSize) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiCheckboxMark(checked = false, size = size)
        KkugiCheckboxMark(checked = true, size = size)
        KkugiCheckboxMark(checked = false, size = size, enabled = false)
        KkugiCheckboxMark(checked = true, size = size, enabled = false)
    }
}
