package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.KkugiTypography
import com.nyamnyam.designsystem.theme.tabularNumbers

/**
 * 수량 선택 크기(규격 7). 높이, 모서리, 아이콘 크기는 SEED quantity-picker 값이다.
 * 줄이기·늘리기 버튼은 높이와 같은 정사각형이다.
 */
enum class KkugiQuantityPickerSize(
    internal val height: Dp,
    internal val radius: Dp,
    internal val iconSize: Dp,
) {
    /** 40. 식사 확인, 체중 코치처럼 한 줄 안에 놓는 수량. 값 글자는 t5 */
    Medium(40.dp, KkugiRadius.r2, 18.dp),

    /** 52. 운동 세트 입력처럼 크게 다루는 수량. 값 글자는 t6 */
    Large(52.dp, KkugiRadius.r3, 22.dp),
}

/**
 * 꾸기 수량 선택. 왼쪽 줄이기(−), 가운데 값, 오른쪽 늘리기(+)로 이뤄진다.
 * 예: `KkugiQuantityPicker(value = "60", onDecrease = { weight -= 1 }, onIncrease = { weight += 1 })`
 * 너비는 내용에 맞춘다. 칸을 채우려면 [modifier]에 `fillMaxWidth()`를 주며, 이때 값이 가운데에 놓인다.
 *
 * @param value 보여 줄 값. 소수점 자리나 단위 같은 모양은 호출하는 쪽이 정해서 넘긴다(예: "60", "1.5")
 * @param enabled false면 줄이기·늘리기 모두 눌리지 않고 값도 흐려진다
 * @param decreaseEnabled false면 줄이기만 막는다(최솟값에 닿았을 때)
 * @param increaseEnabled false면 늘리기만 막는다(최댓값에 닿았을 때)
 * @param isError true면 테두리가 빨갛고 굵어진다
 * @param decreaseLabel 줄이기 버튼을 TalkBack이 읽는 이름
 * @param increaseLabel 늘리기 버튼을 TalkBack이 읽는 이름
 * @param onValueClick 가운데 값을 눌렀을 때. 체중처럼 ±로 멀리 가기 번거로운 값을 직접 입력하도록 바꿀 때 쓴다(S15P31E101-71). null이면 값은 눌리지 않는다
 * @param valueClickLabel 값을 눌렀을 때의 동작을 TalkBack이 읽는 이름
 * @param valueContentDescription 값을 TalkBack이 읽을 말. null이면 화면의 값 글자를 그대로 읽는다. 예: "체중, 67.6킬로그램"
 */
@Composable
fun KkugiQuantityPicker(
    value: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    modifier: Modifier = Modifier,
    size: KkugiQuantityPickerSize = KkugiQuantityPickerSize.Medium,
    enabled: Boolean = true,
    decreaseEnabled: Boolean = true,
    increaseEnabled: Boolean = true,
    isError: Boolean = false,
    decreaseLabel: String = "줄이기",
    increaseLabel: String = "늘리기",
    onValueClick: (() -> Unit)? = null,
    valueClickLabel: String = "직접 입력",
    valueContentDescription: String? = null,
) {
    val colors = KkugiTheme.colors
    val shape = RoundedCornerShape(size.radius)
    val valueClick =
        if (onValueClick != null) {
            Modifier.clickable(enabled = enabled, onClickLabel = valueClickLabel, role = Role.Button, onClick = onValueClick)
        } else {
            Modifier
        }
    Row(
        modifier =
            modifier
                .height(size.height)
                .background(colors.bgLayerDefault, shape)
                .border(
                    width = if (isError) 2.dp else 1.dp,
                    color = if (isError) colors.fgCritical else colors.strokeNeutralWeak,
                    shape = shape,
                ),
        // 너비가 남으면 버튼은 양 끝에 붙고 값이 가운데에 놓인다
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StepButton(
            icon = KkugiIcons.minus,
            label = decreaseLabel,
            onClick = onDecrease,
            enabled = enabled && decreaseEnabled,
            size = size,
            shape = shape,
        )
        // fill = false라서 내용만큼만 차지하되, 두 버튼을 먼저 잰 뒤 남는 자리 안에서 줄어든다.
        // 값을 누를 수 있을 때 누르는 영역은 글자가 아니라 부품 높이 전체다(± 버튼과 같은 높이)
        Box(
            modifier =
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxHeight()
                    .then(valueClick)
                    .padding(horizontal = 8.dp)
                    .semantics(mergeDescendants = true) {
                        liveRegion = LiveRegionMode.Polite
                        if (valueContentDescription != null) contentDescription = valueContentDescription
                    },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = value,
                color = if (enabled) colors.fgNeutral else colors.fgDisabled,
                style = size.valueStyle(KkugiTheme.typography),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        StepButton(
            icon = KkugiIcons.plus,
            label = increaseLabel,
            onClick = onIncrease,
            enabled = enabled && increaseEnabled,
            size = size,
            shape = shape,
        )
    }
}

/** 줄이기·늘리기 버튼. 눌린 동안 배경이 어두워지고 살짝 작아진다(규격 7, 10) */
@Composable
private fun StepButton(
    @DrawableRes icon: Int,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    size: KkugiQuantityPickerSize,
    shape: Shape,
) {
    val colors = KkugiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // 눌리지 않을 때는 같은 색의 투명으로 두어 색이 자연스럽게 섞이게 한다
    val background by animateColorAsState(
        targetValue = if (pressed) colors.bgTransparentPressed else colors.bgTransparentPressed.copy(alpha = 0f),
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "quantityButtonBackground",
    )
    Box(
        modifier =
            Modifier
                .focusRing(interactionSource, shape)
                .pressScale(interactionSource, enabled)
                .size(size.height)
                .background(background, shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        KkugiIcon(
            icon = icon,
            contentDescription = label,
            size = size.iconSize,
            tint = if (enabled) colors.fgNeutral else colors.fgDisabled,
        )
    }
}

// 값은 Medium 굵기에 고정폭 숫자로 그려 자릿수가 바뀌어도 흔들림이 적다. medium은 t5, large는 t6
private fun KkugiQuantityPickerSize.valueStyle(typography: KkugiTypography): TextStyle {
    val base =
        when (this) {
            KkugiQuantityPickerSize.Medium -> typography.t5
            KkugiQuantityPickerSize.Large -> typography.t6
        }
    return base.copy(fontWeight = FontWeight.Medium).tabularNumbers()
}

@Preview(name = "수량 선택", showBackground = true, widthDp = 360)
@Composable
private fun KkugiQuantityPickerPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x4),
        ) {
            KkugiQuantityPicker(value = "60", onDecrease = {}, onIncrease = {})
            KkugiQuantityPicker(value = "1.5", onDecrease = {}, onIncrease = {}, size = KkugiQuantityPickerSize.Large)
            KkugiQuantityPicker(value = "0", onDecrease = {}, onIncrease = {}, decreaseEnabled = false)
            KkugiQuantityPicker(value = "999", onDecrease = {}, onIncrease = {}, isError = true)
            KkugiQuantityPicker(value = "60", onDecrease = {}, onIncrease = {}, enabled = false)
            KkugiQuantityPicker(
                value = "12",
                onDecrease = {},
                onIncrease = {},
                modifier = Modifier.fillMaxWidth(),
                size = KkugiQuantityPickerSize.Large,
            )
        }
    }
}
