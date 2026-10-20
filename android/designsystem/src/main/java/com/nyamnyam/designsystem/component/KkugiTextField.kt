package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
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

/**
 * 입력창 크기(규격 8). 최소 높이, 모서리, 좌우 안쪽 여백, 값과 단위·아이콘 사이 간격, 아이콘 크기는 SEED text-field 값이다.
 */
enum class KkugiTextFieldSize(
    internal val minHeight: Dp,
    internal val radius: Dp,
    internal val sidePadding: Dp,
    internal val gap: Dp,
    internal val iconSize: Dp,
) {
    /** 52. 닉네임, 키, 몸무게처럼 폼 안의 기본 입력. 값 글자는 t5 */
    Large(52.dp, KkugiRadius.r3, 16.dp, 10.dp, 20.dp),

    /** 40. 검색창처럼 목록 위에 놓는 작은 입력. 값 글자는 t4 */
    Medium(40.dp, KkugiRadius.r2, 14.dp, 8.dp, 16.dp),
}

/**
 * 꾸기 입력창(outline). 예: `KkugiTextField(value = height, onValueChange = { height = it }, label = "키", unit = "cm")`
 * 가로는 기본으로 부모 너비를 채운다. 너비를 줄이려면 [modifier]에 `width()`나 `weight()`를 준다.
 *
 * 라벨, 입력 상자, 설명 또는 오류 한 줄을 한 의미 묶음으로 그려서 TalkBack이 입력과 함께 라벨을 읽는다.
 *
 * @param label 입력 위에 두는 제목. 없으면 입력 상자만 나온다
 * @param optional true면 라벨 옆에 "(선택)"을 붙인다
 * @param placeholder 값이 비었을 때 보이는 안내 글자
 * @param unit 입력 상자 오른쪽 안에 붙는 단위(cm, kg, 년)
 * @param description 입력 아래 한 줄 설명. [errorMessage]가 있으면 오류가 설명을 대신한다
 * @param errorMessage 입력 아래에 아이콘과 함께 알리는 오류 문구. 있으면 테두리가 포커스와 상관없이 빨갛게 바뀐다
 * @param readOnly true면 [enabled]가 꺼진 것과 같은 모양이 된다. 값은 그대로 읽히고 복사할 수 있다
 * @param prefixIcon 값 앞 아이콘(돋보기 등). 장식이라 읽어 주지 않는다
 * @param suffix 단위 뒤, 오른쪽 끝에 놓는 내용(지우기 버튼 등). 크기와 색은 호출하는 쪽이 정한다
 * @param visualTransformation 값은 그대로 두고 보이는 글자만 바꾼다(생년월일 숫자에 점 넣기 등). [value]에 꾸밈 글자를
 * 직접 넣으면 커서가 꾸밈 글자만큼 뒤처지므로 이것을 쓴다
 */
@Composable
fun KkugiTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    optional: Boolean = false,
    placeholder: String? = null,
    unit: String? = null,
    description: String? = null,
    errorMessage: String? = null,
    size: KkugiTextFieldSize = KkugiTextFieldSize.Large,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    @DrawableRes prefixIcon: Int? = null,
    suffix: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = KkugiTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val isError = errorMessage != null
    val locked = !enabled || readOnly
    val valueStyle = size.valueStyle(KkugiTheme.typography)
    val shape = RoundedCornerShape(size.radius)

    // 오류는 포커스와 상관없이 가장 먼저 적용한다
    val borderColor by animateColorAsState(
        targetValue =
            when {
                isError -> colors.fgCritical
                focused -> colors.strokeNeutralContrast
                else -> colors.strokeNeutralWeak
            },
        animationSpec = tween(KkugiMotion.D2, easing = KkugiMotion.easing),
        label = "textFieldBorder",
    )

    // 굵은 테두리도 상자 안쪽으로 그려지므로 상자 크기는 변하지 않는다
    val borderWidth = if (isError || focused) 2.dp else 1.dp

    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth().semantics { if (errorMessage != null) error(errorMessage) },
        enabled = enabled,
        readOnly = readOnly,
        textStyle = valueStyle.copy(color = if (locked) colors.fgDisabled else colors.fgNeutral),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = true,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        cursorBrush = SolidColor(colors.fgNeutral),
    ) { innerTextField ->
        // 라벨과 설명도 장식 상자 안에 그려야 TalkBack이 입력과 함께 읽는다
        Column {
            if (label != null) {
                FieldLabel(label = label, optional = optional)
            }
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = size.minHeight)
                        .then(if (locked) Modifier.background(colors.bgDisabled, shape) else Modifier)
                        .border(borderWidth, borderColor, shape)
                        .padding(horizontal = size.sidePadding, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(size.gap),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (prefixIcon != null) {
                    KkugiIcon(prefixIcon, contentDescription = null, size = size.iconSize, tint = colors.fgNeutralMuted)
                }
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder != null) {
                        Text(
                            text = placeholder,
                            color = if (locked) colors.fgDisabled else colors.fgPlaceholder,
                            style = valueStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    innerTextField()
                }
                if (unit != null) {
                    Text(text = unit, color = colors.fgNeutralSubtle, style = valueStyle, maxLines = 1)
                }
                suffix?.invoke()
            }
            FieldFooter(description = description, errorMessage = errorMessage)
        }
    }
}

/** 입력 위 라벨. 선택 항목이면 오른쪽에 작은 "(선택)"이 붙는다. 헤더 좌우 2dp, 아래 8dp(규격 8) */
@Composable
private fun FieldLabel(
    label: String,
    optional: Boolean,
) {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    Row(modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 8.dp)) {
        Text(text = label, modifier = Modifier.alignByBaseline(), color = colors.fgNeutral, style = typography.t5)
        if (optional) {
            Text(
                text = "(선택)",
                modifier = Modifier.padding(start = 4.dp).alignByBaseline(),
                color = colors.fgNeutralSubtle,
                style = typography.t4,
            )
        }
    }
}

/** 입력 아래 한 줄. 오류가 있으면 오류가 설명을 대신한다. 푸터 좌우 2dp, 위 8dp(규격 8) */
@Composable
private fun FieldFooter(
    description: String?,
    errorMessage: String?,
) {
    val colors = KkugiTheme.colors
    val typography = KkugiTheme.typography
    if (errorMessage != null) {
        // 오류 문구는 입력창의 error()로 한 번 읽히므로 이 줄은 TalkBack에서 숨긴다
        Row(
            modifier = Modifier.padding(start = 2.dp, top = 8.dp, end = 2.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // 아이콘 14dp를 첫 줄 글자(줄 높이 19) 가운데에 맞춘다
            KkugiIcon(
                icon = KkugiIcons.exclamationmarkCircleFill,
                contentDescription = null,
                modifier = Modifier.padding(top = 2.dp),
                size = 14.dp,
                tint = colors.fgCritical,
            )
            Text(text = errorMessage, color = colors.fgCritical, style = typography.t4)
        }
    } else if (description != null) {
        Text(
            text = description,
            modifier = Modifier.padding(start = 2.dp, top = 8.dp, end = 2.dp),
            color = colors.fgNeutralMuted,
            style = typography.t4,
        )
    }
}

// 값, placeholder, 단위가 같은 크기를 쓴다. large는 t5, medium은 t4. 모두 Regular
private fun KkugiTextFieldSize.valueStyle(typography: KkugiTypography): TextStyle =
    when (this) {
        KkugiTextFieldSize.Large -> typography.t5
        KkugiTextFieldSize.Medium -> typography.t4
    }

@Preview(name = "입력창 큰 크기", showBackground = true, widthDp = 360)
@Composable
private fun KkugiTextFieldLargePreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x5),
        ) {
            KkugiTextField(
                value = "",
                onValueChange = {},
                label = "닉네임",
                placeholder = "2~10자로 입력해 주세요",
                description = "한글, 영문, 숫자를 쓸 수 있어요",
            )
            KkugiTextField(value = "175", onValueChange = {}, label = "키", unit = "cm")
            KkugiTextField(
                value = "",
                onValueChange = {},
                label = "목표 체중",
                optional = true,
                placeholder = "0.0",
                unit = "kg",
            )
            KkugiTextField(
                value = "꾸기",
                onValueChange = {},
                label = "닉네임",
                errorMessage = "이미 쓰고 있는 닉네임이에요",
            )
            KkugiTextField(value = "60", onValueChange = {}, label = "몸무게", unit = "kg", enabled = false)
        }
    }
}

@Preview(name = "입력창 작은 크기", showBackground = true, widthDp = 360)
@Composable
private fun KkugiTextFieldMediumPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(KkugiTheme.spacing.globalGutter),
            verticalArrangement = Arrangement.spacedBy(KkugiTheme.spacing.x5),
        ) {
            KkugiTextField(
                value = "",
                onValueChange = {},
                placeholder = "음식 이름을 검색해요",
                size = KkugiTextFieldSize.Medium,
                prefixIcon = KkugiIcons.magnifyingglass,
            )
            KkugiTextField(
                value = "닭가슴살",
                onValueChange = {},
                size = KkugiTextFieldSize.Medium,
                prefixIcon = KkugiIcons.magnifyingglass,
                suffix = {
                    KkugiIcon(
                        icon = KkugiIcons.xmark,
                        contentDescription = "지우기",
                        size = 16.dp,
                        tint = KkugiTheme.colors.fgPlaceholder,
                    )
                },
            )
        }
    }
}
