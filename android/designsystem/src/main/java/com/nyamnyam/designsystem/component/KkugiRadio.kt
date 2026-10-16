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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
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
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme

/**
 * 꾸기 라디오 표시(규격 5절). 누를 수 없는 그림이다.
 * 셀렉트박스 오른쪽처럼 상자 전체가 눌리는 곳, 목록 오른쪽처럼 줄 전체가 눌리는 곳에서 선택 상태만 보여 줄 때 쓴다.
 * 직접 눌리는 라디오는 [KkugiRadio]를 쓴다.
 * [selected]면 주황 원 안에 흰 점, 아니면 회색 테두리만 보인다. [enabled]가 false면 회색으로 흐려진다.
 */
@Composable
fun KkugiRadioMark(
    selected: Boolean,
    modifier: Modifier = Modifier,
    size: KkugiMarkSize = KkugiMarkSize.Large,
    enabled: Boolean = true,
) {
    RadioMarkImpl(
        selected = selected,
        size = size,
        enabled = enabled,
        pressed = false,
        modifier = modifier,
    )
}

/**
 * 꾸기 라디오. 목록 안에서 하나만 고를 때 쓴다(활동량 목록 오른쪽).
 * 보이는 크기는 24dp여도 누르는 영역은 48dp로 넓어진다(규격 7.2).
 * [onClick]이 null이면 표시만 한다. 줄 전체를 누르는 목록처럼 줄이 눌림과 접근성 상태를 맡을 때 쓴다.
 * [pressFeedback]이 false면 누를 때 작아지지 않는다. 목록 오른쪽과 셀렉트박스 안에서는 끈다(규격 5절·10절).
 */
@Composable
fun KkugiRadio(
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    size: KkugiMarkSize = KkugiMarkSize.Large,
    enabled: Boolean = true,
    pressFeedback: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val interactiveModifier =
        if (onClick != null) {
            Modifier
                .minimumInteractiveComponentSize()
                .selectable(
                    selected = selected,
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
        } else {
            Modifier
        }
    Box(
        modifier = modifier.then(interactiveModifier),
        contentAlignment = Alignment.Center,
    ) {
        RadioMarkImpl(
            selected = selected,
            size = size,
            enabled = enabled,
            pressed = pressed,
            modifier =
                Modifier
                    .focusRing(interactionSource, CircleShape)
                    .pressScale(interactionSource, enabled && pressFeedback),
        )
    }
}

@Composable
private fun RadioMarkImpl(
    selected: Boolean,
    size: KkugiMarkSize,
    enabled: Boolean,
    pressed: Boolean,
    modifier: Modifier,
) {
    val colors = KkugiTheme.colors
    val fill by animateColorAsState(
        targetValue =
            when {
                // 비활성 선택은 속이 비고 테두리와 점만 남는다. 알파 0 색으로 부드럽게 비운다
                !enabled && selected -> colors.bgNeutralWeakPressed.copy(alpha = 0f)
                !enabled -> colors.bgNeutralWeakPressed
                selected && pressed -> colors.bgBrandSolidPressed
                selected -> colors.bgBrandSolid
                pressed -> colors.bgTransparentPressed
                // 투명으로 바뀔 때 검정을 거치지 않도록 주황의 알파 0을 쓴다
                else -> colors.bgBrandSolid.copy(alpha = 0f)
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "radioFill",
    )
    val borderColor by animateColorAsState(
        targetValue =
            when {
                // 선택되면 테두리가 없다. 회색의 알파 0으로 부드럽게 사라지게 한다
                selected && enabled -> colors.strokeNeutralWeak.copy(alpha = 0f)
                selected -> colors.bgNeutralWeakPressed
                else -> colors.strokeNeutralWeak
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "radioBorder",
    )
    val dotAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "radioDot",
    )
    val dotSize = if (enabled) size.radioDotSize() else size.radioDisabledDotSize()
    val dotColor = if (enabled) colors.staticWhite else colors.bgNeutralWeakPressed
    Box(
        modifier = modifier.size(size.radioSize()).background(fill, CircleShape).border(1.dp, borderColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.graphicsLayer { alpha = dotAlpha }.size(dotSize).background(dotColor, CircleShape))
    }
}

private fun KkugiMarkSize.radioSize(): Dp =
    when (this) {
        KkugiMarkSize.Medium -> 20.dp
        KkugiMarkSize.Large -> 24.dp
    }

private fun KkugiMarkSize.radioDotSize(): Dp =
    when (this) {
        KkugiMarkSize.Medium -> 8.dp
        KkugiMarkSize.Large -> 10.dp
    }

// 비활성 선택은 점이 조금 더 크다(규격 5절)
private fun KkugiMarkSize.radioDisabledDotSize(): Dp =
    when (this) {
        KkugiMarkSize.Medium -> 10.dp
        KkugiMarkSize.Large -> 12.dp
    }

@Preview(showBackground = true)
@Composable
private fun KkugiRadioPreview() {
    var selected by remember { mutableStateOf(true) }

    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.x4),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        ) {
            RadioMarkRow(KkugiMarkSize.Large)
            RadioMarkRow(KkugiMarkSize.Medium)
            Row(
                horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                KkugiRadio(selected = selected, onClick = { selected = !selected })
                KkugiRadio(selected = selected, onClick = { selected = !selected }, pressFeedback = false)
                KkugiRadio(selected = selected, onClick = null)
            }
        }
    }
}

// 왼쪽부터 미선택, 선택, 비활성 미선택, 비활성 선택
@Composable
private fun RadioMarkRow(size: KkugiMarkSize) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KkugiRadioMark(selected = false, size = size)
        KkugiRadioMark(selected = true, size = size)
        KkugiRadioMark(selected = false, size = size, enabled = false)
        KkugiRadioMark(selected = true, size = size, enabled = false)
    }
}
