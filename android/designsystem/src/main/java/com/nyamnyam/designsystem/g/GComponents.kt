package com.nyamnyam.designsystem.g

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D

/** [Line]은 `.cta3`(흰 바탕, 안쪽 1.5 #CED4DA 테두리)이다. W12 `계속하기`에 쓴다 */
enum class GButtonTone { Primary, Neutral, Dark, Danger, Outline, Line }

/** `.cta`는 [Large](52, 15px), M5의 보조 버튼 `height:44px;font-size:13px`는 [Small]이다 */
enum class GButtonSize { Large, Small }

/** `.chip`은 [Neutral], `.chip.bl`은 [Blue]. 선택(`.chip.on`)은 톤보다 우선한다 */
enum class GChipTone { Neutral, Blue }

@Composable
fun GText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = GTheme.typography.body,
    color: Color = GTheme.colors.text,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    val lineHeightPx = with(LocalDensity.current) { style.resolvedLineHeightPx(this) }
    Text(
        text,
        modifier = modifier.cssLineBox(lineHeightPx),
        style = style,
        color = color,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
    )
}

/**
 * 한국어 문장을 어절(띄어쓰기) 단위로 줄바꿈한다. 기본값은 글자 단위라 "취소돼/요."처럼 낱말 가운데서 끊긴다(S15P31E101-667).
 * 여러 줄로 넘어갈 수 있는 안내 문장과 확인 창 문구에 쓴다. 어절 줄바꿈은 Android 13(API 33)부터 적용되고, 그 아래에서는 글자 단위 그대로다.
 * 규칙은 글자의 언어가 한국어일 때 적용되므로, 기기 언어가 영어여도 같게 보이도록 언어를 고정한다
 */
fun TextStyle.gWordWrap(): TextStyle =
    copy(lineBreak = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase), localeList = KOREAN)

private val KOREAN = LocaleList("ko-KR")

/** 글자 스타일의 줄 높이(px). em이면 글자 크기에 곱한다. 정할 수 없으면 NaN이다 */
private fun TextStyle.resolvedLineHeightPx(density: Density): Float =
    with(density) {
        when {
            lineHeight.isEm && fontSize.isSp -> lineHeight.value * fontSize.toPx()
            lineHeight.isSp -> lineHeight.toPx()
            else -> Float.NaN
        }
    }

/**
 * CSS처럼 글자 상자의 높이를 `줄 수 × 줄 높이`로 맞춘다.
 *
 * Compose는 줄 높이가 글꼴 높이보다 작으면(예: `.h`의 1.35배 < Noto Sans KR의 약 1.45배) 줄 간격은 줄이지만,
 * 글자가 잘리지 않게 첫 줄 위와 마지막 줄 아래에 줄인 만큼 여백을 다시 붙인다(ui-text `TextLayout.getLineHeightPaddings`).
 * CSS는 줄 상자를 줄 높이대로 잡고 글자를 상자 밖으로 넘쳐 그리므로, 다시 붙은 여백만큼 높이를 줄이고 위아래로 반씩 넘쳐 그린다.
 * 줄 높이가 글꼴 높이 이상이면 붙는 여백이 없어 높이가 그대로다.
 */
private fun Modifier.cssLineBox(lineHeightPx: Float): Modifier {
    if (lineHeightPx.isNaN() || lineHeightPx <= 0f) return this
    val line = ceil(lineHeightPx).toInt()
    return layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        // 다시 붙는 여백은 한 줄 높이보다 훨씬 작다. 4분의 1줄을 더해 내림하면 줄 수가 된다
        val lines = ((placeable.height + line / 4) / line).coerceAtLeast(1)
        val target = (lines * line).coerceIn(constraints.minHeight, constraints.maxHeight)
        if (target >= placeable.height) {
            layout(placeable.width, placeable.height) { placeable.place(0, 0) }
        } else {
            layout(placeable.width, target) { placeable.place(0, -((placeable.height - target) / 2)) }
        }
    }
}

/**
 * `.cta`(Dark), `.cta2`(Neutral), `.cta.red`(Danger), `.cta.off`(비활성).
 * 높이 52, 알약 모양, 15px 700, 아이콘과 글자 사이 8(Neutral은 6). 비활성은 #D5DAE0 바탕에 흰 글자다.
 * Outline은 S1 Google 버튼(흰 바탕, 안쪽 1.5 #DDE2E8 테두리)이다. Line은 `.cta3`(흰 바탕, 안쪽 1.5 #CED4DA 테두리)이다.
 */
@Composable
fun GButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: GButtonTone = GButtonTone.Dark,
    containerColor: Color? = null,
    contentColor: Color? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    size: GButtonSize = GButtonSize.Large,
    horizontalPadding: Dp = GTheme.spacing.large,
) {
    val colors = GTheme.colors
    val background =
        when (tone) {
            GButtonTone.Primary -> colors.primary
            GButtonTone.Neutral -> colors.neutral
            GButtonTone.Dark -> colors.ink
            GButtonTone.Danger -> colors.danger
            GButtonTone.Outline, GButtonTone.Line -> colors.surface
        }
    val foreground =
        if (tone == GButtonTone.Neutral || tone == GButtonTone.Outline || tone == GButtonTone.Line) colors.text else colors.surface
    val ring =
        when (tone) {
            GButtonTone.Outline -> colors.outline
            GButtonTone.Line -> colors.controlBorder
            else -> null
        }
    val container = if (enabled) containerColor ?: background else colors.disabledButton
    val content = if (enabled) contentColor ?: foreground else colors.surface
    val shape = RoundedCornerShape(GTheme.radius.button)
    val height = if (size == GButtonSize.Small) GTheme.spacing.buttonHeightSmall else GTheme.spacing.buttonHeight
    val gap = if (tone == GButtonTone.Neutral) D.BUTTON_GAP_NEUTRAL.dp else D.BUTTON_GAP.dp
    val style = if (size == GButtonSize.Small) GTheme.typography.buttonSmall else GTheme.typography.button
    Row(
        modifier =
            modifier
                .heightIn(min = height)
                .clip(shape)
                .background(container)
                .then(
                    if (ring != null && enabled) Modifier.border(D.BUTTON_OUTLINE.dp, ring, shape) else Modifier,
                ).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                // CSS에는 좌우 여백이 없다(.cta는 블록이라 폭을 채운다). 폭을 채우지 않을 때 글자가 끝에 닿지 않게 둔다.
                // 확인 창처럼 좁은 단추를 나란히 둘 때는 [horizontalPadding]을 줄여 글자가 잘리지 않게 한다
                .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            leadingIcon?.invoke()
            Text(text, style = style, color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * `.card`: 흰 바탕, 모서리 16, 그림자 `0 1px 3px rgba(31,35,40,.05)`. CSS `.card`에는 안쪽 여백이 없고 화면마다
 * 정한다(`padding:14px`, `10px 14px`, `12px 14px`). 기본값 14는 기존 호출을 위한 것이다.
 * [shadow]가 false이면 `box-shadow:none` 변형이다.
 */
@Composable
fun GCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = GTheme.colors.surface,
    contentPadding: PaddingValues = PaddingValues(GTheme.spacing.cardPadding),
    verticalSpacing: Dp = GTheme.spacing.small,
    shadow: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(GTheme.radius.card)
    val shadowColor = GTheme.colors.cardShadow
    Column(
        modifier =
            modifier
                .then(
                    if (shadow) {
                        Modifier.gCssShadow(shape, GCssShadow(y = D.CARD_SHADOW_Y.dp, blur = D.CARD_SHADOW_BLUR.dp, color = shadowColor))
                    } else {
                        Modifier
                    },
                ).clip(shape)
                .background(color)
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        content = content,
    )
}

/**
 * `.field`: 흰 바탕, 모서리 14, 안쪽 여백 12·14, 15px, 안쪽 1.5 테두리(#E9ECEF, 초점일 때 `.field.on` #5AA5F0).
 * [leadingIcon]은 18 크기, [onClear]를 주면 값이 있을 때 오른쪽에 16 크기 지우기(`x`) 아이콘을 보인다.
 */
@Composable
fun GTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    suffix: String? = null,
    isError: Boolean = false,
    supportingText: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    labelVisible: Boolean = true,
    leadingIcon: String? = null,
    onClear: (() -> Unit)? = null,
    clearContentDescription: String = "지우기",
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = GTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val ring =
        when {
            isError -> colors.danger
            focused -> colors.primary
            else -> colors.line
        }
    val shape = RoundedCornerShape(GTheme.radius.field)
    val inputStyle = GTheme.typography.input.copy(color = if (enabled) colors.text else colors.muted)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        // 라벨을 숨겨도 접근성 이름은 남긴다. 검색창처럼 자리표시 문구가 라벨을 대신하는 입력에 쓴다
        if (labelVisible) {
            GText(label, modifier = Modifier.clearAndSetSemantics { }, style = GTheme.typography.lbl, color = colors.muted)
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            enabled = enabled,
            textStyle = inputStyle,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            cursorBrush = SolidColor(colors.primaryInk),
            decorationBox = { innerTextField ->
                Row(
                    Modifier
                        .clip(shape)
                        .background(colors.surface)
                        .border(D.FIELD_RING.dp, ring, shape)
                        .padding(horizontal = D.FIELD_PADDING_H.dp, vertical = D.FIELD_PADDING_V.dp),
                    horizontalArrangement = Arrangement.spacedBy(D.FIELD_GAP.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (leadingIcon != null) GIcon(leadingIcon, null, size = D.FIELD_LEADING_ICON.dp)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) GText(placeholder, style = inputStyle, color = colors.muted)
                        innerTextField()
                    }
                    if (suffix != null) GText(suffix, color = colors.muted)
                    if (onClear != null && value.isNotEmpty() && enabled) {
                        GIconButton("x", clearContentDescription, onClear, tint = colors.muted, size = D.FIELD_CLEAR_ICON.dp)
                    }
                }
            },
        )
        if (supportingText != null) {
            GText(supportingText, style = GTheme.typography.lbl, color = if (isError) colors.danger else colors.muted)
        }
    }
}

/**
 * `.chip`: 높이 30, 좌우 12, 알약 모양, 12.5px 600, 회색 바탕. `.chip.on`은 잉크 바탕·흰 글자,
 * `.chip.bl`은 연한 파랑 바탕·진한 파랑 글자다. [trailingIcon]은 14 크기(`down` 등)로 글자 오른쪽 4 간격에 둔다.
 */
@Composable
fun GChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: GChipTone = GChipTone.Neutral,
    trailingIcon: String? = null,
    containerColor: Color? = null,
    contentColor: Color? = null,
) {
    val colors = GTheme.colors
    val background =
        when {
            selected -> colors.ink
            tone == GChipTone.Blue -> colors.primarySoft
            else -> colors.neutral
        }
    val foreground =
        when {
            selected -> colors.surface
            tone == GChipTone.Blue -> colors.primaryInk
            else -> colors.text
        }
    val fg = contentColor ?: foreground
    Row(
        modifier =
            modifier
                .heightIn(min = GTheme.spacing.chipHeight)
                .clip(CircleShape)
                .background(containerColor ?: background)
                .selectable(selected = selected, enabled = enabled, role = Role.Checkbox, onClick = onClick)
                .padding(horizontal = D.CHIP_PADDING.dp),
        horizontalArrangement = Arrangement.spacedBy(D.CHIP_GAP.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = GTheme.typography.chip, color = fg, maxLines = 1)
        if (trailingIcon != null) GIcon(trailingIcon, null, tint = fg, size = D.CHIP_ICON.dp)
    }
}

/** HTML `ic(name, size)`. 기본 크기는 22이며 [size]로 HTML의 크기 인자를 그대로 옮긴다 */
@Composable
fun GIcon(
    name: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = GTheme.colors.text,
    size: Dp = GTheme.spacing.icon,
) {
    if (name == "flame") {
        GFlame(modifier, tint, contentDescription, size)
        return
    }
    Icon(
        painter = painterResource(requireNotNull(GAssets.icons[name]) { "Unknown G icon: $name" }),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

/** The original flameF helper has a white inner flame which must not receive the outer tint. */
@Composable
fun GFlame(
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.pink,
    contentDescription: String? = null,
    size: Dp = GTheme.spacing.icon,
) {
    val white = GTheme.colors.surface
    val vector =
        remember(color, white, size) {
            ImageVector
                .Builder("GFlame", size, size, 24f, 24f)
                .apply {
                    addPath(
                        PathParser()
                            .parsePathString(
                                "M12 2c1 4 7 6.5 7 12.5A7 7 0 0 1 5 14.5c0-3.5 2.5-5 2.5-8 2.5 1.5 3.5 3.5 3.5 6 1.5-2.5 1.5-7 1-10.5z",
                            ).toNodes(),
                        fill = SolidColor(color),
                    )
                    addPath(
                        PathParser()
                            .parsePathString(
                                "M12 13c.6 2 3 3 3 5.5a3 3 0 0 1-6 0c0-1.5 1-2.3 1.5-3.3.6.8 1 1.5 1 2.3.4-1.2.7-2.8.5-4.5z",
                            ).toNodes(),
                        fill = SolidColor(white),
                        fillAlpha = 0.55f,
                    )
                }.build()
        }
    Icon(vector, contentDescription, modifier.size(size), tint = Color.Unspecified)
}

/**
 * 아이콘만 있는 버튼. 레이아웃은 아이콘 크기 그대로이고(HTML에 버튼 바탕이 없다), 누르는 영역은 Compose 히트 테스트가
 * 48dp까지 넓힌다. 누르는 동안 아이콘 크기의 원 모양으로 덮는다.
 */
@Composable
fun GIconButton(
    name: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = GTheme.colors.text,
    size: Dp = GTheme.spacing.icon,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier.clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GIcon(name, contentDescription, tint = tint, size = size)
    }
}

@Composable
fun GCharacter(
    pose: String = "front",
    modifier: Modifier = Modifier,
    contentDescription: String? = "꾸기",
) {
    Image(
        painter = painterResource(requireNotNull(GAssets.characters[pose]) { "Unknown G character pose: $pose" }),
        contentDescription = contentDescription,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

/**
 * 뱃지 그림(S15P31E101-636). [code]에 맞는 그림이 있으면 그리고, 없으면 `false`를 돌려준다.
 *
 * 부르는 쪽은 `false`일 때 묶음 기본 메달로 떨어뜨린다. 그림 파일이 하나도 없어도 화면이 지금과 같다.
 * 그림은 장식이라 낭독하지 않는다. 뱃지 이름과 상태는 바깥 칸이 읽어 준다.
 *
 * @return 그림을 그렸으면 true
 */
@Composable
fun GBadgeArt(
    code: String,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
): Boolean {
    val art = if (locked) GBadgeAssets.locked else GBadgeAssets.art[code] ?: return false
    Image(
        painter = painterResource(art),
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
    return true
}

/** 앱바 위 여백. 모든 화면이 같은 값을 쓴다 */
private val APP_BAR_TOP_PADDING = 6.dp

/**
 * `.nv`: 높이 32, `grid-template-columns:1fr auto 1fr`. 왼쪽 칸은 22 크기 아이콘(`back`, 닫기는 `x`),
 * 가운데는 15px 700 제목, 오른쪽 칸은 [action]이다. 제목은 늘 화면 가운데에 놓인다.
 * 좌우 여백(gutter)과 위 여백 6은 이 부품이 정한다. 그래서 화면마다 뒤로 버튼 위치가 같다.
 * 부르는 쪽은 여백을 더하지 않는다. 부모가 이미 좌우 gutter를 두었으면 [padHorizontal]을 false로 해 겹치지 않게 한다.
 * 이때 부모는 위 여백을 두지 않는다. 위 여백은 이 부품이 정한다.
 */
@Composable
fun GAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
    navigationIcon: String = "back",
    navigationContentDescription: String = if (navigationIcon == "x") "닫기" else "뒤로",
    padHorizontal: Boolean = true,
) {
    val sideInset = if (padHorizontal) GTheme.spacing.gutter else 0.dp
    Layout(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(start = sideInset, end = sideInset, top = APP_BAR_TOP_PADDING)
                .heightIn(min = GTheme.spacing.appBarHeight),
        content = {
            Box { if (onBack != null) GIconButton(navigationIcon, navigationContentDescription, onBack) }
            GText(title, style = GTheme.typography.appBar, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box { action?.invoke() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val start = measurables[0].measure(loose)
        val end = measurables[2].measure(loose)
        val side = maxOf(start.width, end.width)
        val width = constraints.maxWidth
        val title = measurables[1].measure(loose.copy(maxWidth = (width - side * 2).coerceAtLeast(0)))
        val height = maxOf(constraints.minHeight, start.height, end.height, title.height)
        layout(width, height) {
            start.place(0, (height - start.height) / 2)
            title.place((width - title.width) / 2, (height - title.height) / 2)
            end.place(width - end.width, (height - end.height) / 2)
        }
    }
}

@Composable
fun GCallout(
    text: String,
    modifier: Modifier = Modifier,
    icon: String = "chat",
) {
    Row(
        modifier = modifier.background(GTheme.colors.primarySoft, RoundedCornerShape(GTheme.radius.field)).padding(GTheme.spacing.gap),
        horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GIcon(icon, null, tint = GTheme.colors.primaryInk)
        GText(text, Modifier.weight(1f), color = GTheme.colors.primaryInk)
    }
}

/**
 * `say()`: 40 크기 꾸기와 말풍선(`.bub`) 사이 8. 말풍선은 회색 바탕, 모서리 14, 안쪽 10·12, 12.5px이며
 * 첫 줄에 "꾸기"(12px 700 #2E6DB4)를 둔다. [white]가 true이면 `.say.wh`(흰 말풍선)이다.
 */
@Composable
fun GSpeechBubble(
    text: String,
    modifier: Modifier = Modifier,
    pose: String = "f-smile",
    white: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(GTheme.spacing.small), verticalAlignment = Alignment.CenterVertically) {
        GCharacter(pose, Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        Column(
            Modifier
                .weight(1f)
                .background(
                    if (white) GTheme.colors.surface else GTheme.colors.neutral,
                    RoundedCornerShape(D.BUBBLE_RADIUS.dp),
                ).padding(horizontal = D.BUBBLE_PADDING_H.dp, vertical = D.BUBBLE_PADDING_V.dp),
        ) {
            GText("꾸기", style = GTheme.typography.lbl.copy(fontWeight = FontWeight.Bold), color = GTheme.colors.primaryInk)
            GText(text, style = GTheme.typography.bubble)
        }
    }
}
