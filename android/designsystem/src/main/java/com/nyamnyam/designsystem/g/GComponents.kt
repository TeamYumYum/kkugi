package com.nyamnyam.designsystem.g

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign

enum class GButtonTone { Primary, Neutral, Dark, Danger, Outline }

@Composable
fun GText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = GTheme.typography.body,
    color: Color = GTheme.colors.text,
    textAlign: TextAlign? = null,
) {
    Text(text, modifier = modifier, style = style, color = color, textAlign = textAlign)
}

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
) {
    val colors = GTheme.colors
    val background =
        when (tone) {
            GButtonTone.Primary -> colors.primary
            GButtonTone.Neutral -> colors.neutral
            GButtonTone.Dark -> colors.ink
            GButtonTone.Danger -> colors.danger
            GButtonTone.Outline -> colors.surface
        }
    val foreground = if (tone == GButtonTone.Neutral || tone == GButtonTone.Outline) colors.text else colors.surface
    Button(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = GTheme.spacing.touchTarget, minHeight = GTheme.spacing.buttonHeight),
        enabled = enabled,
        shape = RoundedCornerShape(GTheme.radius.button),
        border = if (tone == GButtonTone.Outline) BorderStroke(GTheme.spacing.hairline, colors.line) else null,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = containerColor ?: background,
                contentColor = contentColor ?: foreground,
                disabledContainerColor = colors.disabledButton,
                disabledContentColor = colors.surface,
            ),
    ) {
        if (leadingIcon != null) {
            leadingIcon()
            Spacer(Modifier.width(GTheme.spacing.small))
        }
        Text(text, style = GTheme.typography.button)
    }
}

@Composable
fun GCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    color: Color = GTheme.colors.surface,
    content: @Composable ColumnScope.() -> Unit,
) {
    val clickModifier =
        if (onClick !=
            null
        ) {
            Modifier
                .defaultMinSize(
                    minWidth = GTheme.spacing.touchTarget,
                    minHeight = GTheme.spacing.touchTarget,
                ).clickable(onClick = onClick)
        } else {
            Modifier
        }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(GTheme.radius.card),
        color = color,
        shadowElevation = GTheme.spacing.hairline,
    ) {
        Column(
            modifier = clickModifier.padding(GTheme.spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small),
            content = content,
        )
    }
}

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
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(GTheme.spacing.small)) {
        // 라벨을 숨겨도 접근성 이름은 남긴다. 검색창처럼 자리표시 문구가 라벨을 대신하는 입력에 쓴다
        if (labelVisible) {
            GText(label, modifier = Modifier.clearAndSetSemantics { }, style = GTheme.typography.label)
        }
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = GTheme.spacing.inputHeight).semantics { contentDescription = label },
            enabled = enabled,
            textStyle = GTheme.typography.input,
            singleLine = singleLine,
            isError = isError,
            keyboardOptions = keyboardOptions,
            visualTransformation = visualTransformation,
            placeholder = { GText(placeholder, color = GTheme.colors.muted) },
            suffix = suffix?.let { { GText(it, color = GTheme.colors.muted) } },
            supportingText =
                supportingText?.let {
                    { GText(it, style = GTheme.typography.caption, color = if (isError) GTheme.colors.danger else GTheme.colors.muted) }
                },
            shape = RoundedCornerShape(GTheme.radius.field),
            colors =
                OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = GTheme.colors.surface,
                    unfocusedContainerColor = GTheme.colors.surface,
                    focusedBorderColor = GTheme.colors.primary,
                    unfocusedBorderColor = GTheme.colors.line,
                    cursorColor = GTheme.colors.primaryInk,
                ),
        )
    }
}

@Composable
fun GChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = modifier.defaultMinSize(minWidth = GTheme.spacing.touchTarget, minHeight = GTheme.spacing.touchTarget),
        enabled = enabled,
        label = { Text(text, style = GTheme.typography.label) },
        shape = RoundedCornerShape(GTheme.radius.chip),
        border = null,
        colors =
            FilterChipDefaults.filterChipColors(
                containerColor = GTheme.colors.neutral,
                labelColor = GTheme.colors.text,
                selectedContainerColor = GTheme.colors.ink,
                selectedLabelColor = GTheme.colors.surface,
            ),
    )
}

@Composable
fun GIcon(
    name: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = GTheme.colors.text,
) {
    if (name == "flame") {
        GFlame(modifier, tint, contentDescription)
        return
    }
    Icon(
        painter = painterResource(requireNotNull(GAssets.icons[name]) { "Unknown G icon: $name" }),
        contentDescription = contentDescription,
        modifier = modifier.size(GTheme.spacing.icon),
        tint = tint,
    )
}

/** The original flameF helper has a white inner flame which must not receive the outer tint. */
@Composable
fun GFlame(
    modifier: Modifier = Modifier,
    color: Color = GTheme.colors.pink,
    contentDescription: String? = null,
) {
    val iconSize = GTheme.spacing.icon
    val white = GTheme.colors.surface
    val vector =
        remember(color, white, iconSize) {
            ImageVector
                .Builder("GFlame", iconSize, iconSize, 24f, 24f)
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
    Icon(vector, contentDescription, modifier.size(iconSize), tint = Color.Unspecified)
}

@Composable
fun GIconButton(
    name: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = GTheme.colors.text,
) {
    IconButton(
        onClick = onClick,
        modifier = modifier.sizeIn(minWidth = GTheme.spacing.touchTarget, minHeight = GTheme.spacing.touchTarget),
    ) {
        GIcon(name, contentDescription, tint = tint)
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

@Composable
fun GAppBar(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = GTheme.spacing.touchTarget),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(GTheme.spacing.touchTarget)) {
            if (onBack != null) GIconButton("back", "뒤로", onBack)
        }
        GText(title, Modifier.weight(1f), style = GTheme.typography.appBar, textAlign = TextAlign.Center)
        Box(Modifier.defaultMinSize(minWidth = GTheme.spacing.touchTarget)) { action?.invoke() }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GSheet(
    onDismiss: () -> Unit,
    title: String = "",
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = GTheme.colors.surface,
        contentColor = GTheme.colors.text,
        shape = RoundedCornerShape(topStart = GTheme.radius.sheet, topEnd = GTheme.radius.sheet),
        scrimColor = GTheme.colors.scrim,
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(
                        rememberScrollState(),
                    ).padding(horizontal = GTheme.spacing.gutter)
                    .padding(bottom = GTheme.spacing.bottomSpace),
            verticalArrangement = Arrangement.spacedBy(GTheme.spacing.gap),
        ) {
            if (title.isNotBlank()) GText(title, style = GTheme.typography.section)
            content()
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

@Composable
fun GSpeechBubble(
    text: String,
    modifier: Modifier = Modifier,
    pose: String = "f-smile",
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        GCharacter(pose, Modifier.size(GTheme.spacing.characterSmall), contentDescription = null)
        Spacer(Modifier.width(GTheme.spacing.small))
        Column(
            Modifier.weight(1f).background(GTheme.colors.neutral, RoundedCornerShape(GTheme.radius.field)).padding(GTheme.spacing.gap),
        ) {
            GText("꾸기", style = GTheme.typography.label, color = GTheme.colors.primaryInk)
            GText(text)
        }
    }
}
