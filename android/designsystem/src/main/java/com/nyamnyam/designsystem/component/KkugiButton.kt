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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiRadius
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.designsystem.theme.KkugiTypography

/**
 * 버튼 크기(규격 3.1). 높이, 모서리, 글자, 아이콘 크기, 안쪽 여백은 SEED action-button 값이다.
 * 보이는 높이가 48보다 작아도 누르는 영역은 48dp로 넓어진다(규격 7.2).
 */
enum class KkugiButtonSize(
    internal val height: Dp,
    internal val textPadding: PaddingValues,
    internal val iconOnlyPadding: Dp,
    internal val gap: Dp,
    internal val sideIconSize: Dp,
    internal val iconOnlySize: Dp,
) {
    /** 52. 화면 하단 주 행동(다음, 저장, 시작) */
    Large(52.dp, PaddingValues(horizontal = 20.dp, vertical = 14.dp), 14.dp, 8.dp, 22.dp, 22.dp),

    /** 40. 카드 안 행동(시작, 기록하기) */
    Medium(40.dp, PaddingValues(horizontal = 16.dp, vertical = 10.dp), 10.dp, 6.dp, 16.dp, 18.dp),

    /** 36. 목록 오른쪽 작은 행동 */
    Small(36.dp, PaddingValues(horizontal = 14.dp, vertical = 8.dp), 8.dp, 4.dp, 14.dp, 16.dp),

    /** 32. 인라인 보조 행동. 모서리가 원형이다 */
    XSmall(32.dp, PaddingValues(horizontal = 14.dp, vertical = 6.dp), 6.dp, 4.dp, 14.dp, 14.dp),
}

/** 버튼 변형(규격 3.1). `BrandSolid`는 한 화면에 하나, `CriticalSolid`는 대화상자 안에서만 쓴다. */
enum class KkugiButtonVariant {
    /** 주 행동. 주황 배경 `#E14D00`(결정 1) */
    BrandSolid,

    /** 보조 행동(취소, 나중에). 회색 면 */
    NeutralWeak,

    /** 덜 중요한 행동. 테두리만 */
    NeutralOutline,

    /** 다크 배경 위 행동 */
    NeutralSolid,

    /** 삭제, 탈퇴 확정 */
    CriticalSolid,

    /** 앱바 아이콘, 텍스트 버튼(건너뛰기) */
    Ghost,
}

/**
 * 꾸기 버튼. 예: `KkugiButton("저장", onClick = save, modifier = Modifier.fillMaxWidth())`
 * 하단 고정 버튼처럼 가로를 채우려면 [modifier]에 `fillMaxWidth()`를 준다.
 * [loading]이면 글자 대신 진행 표시가 나오고 눌리지 않는다.
 */
@Composable
fun KkugiButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: KkugiButtonSize = KkugiButtonSize.Large,
    variant: KkugiButtonVariant = KkugiButtonVariant.BrandSolid,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes prefixIcon: Int? = null,
    @DrawableRes suffixIcon: Int? = null,
) {
    ButtonContainer(
        onClick = onClick,
        modifier = modifier.semantics { if (loading) contentDescription = text },
        size = size,
        variant = variant,
        enabled = enabled,
        loading = loading,
        contentPadding = size.textPadding,
        minWidth = Dp.Unspecified,
        expandLayoutToTouchTarget = false,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(size.gap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            prefixIcon?.let { KkugiIcon(it, contentDescription = null, size = size.sideIconSize) }
            Text(
                text = text,
                style = size.textStyle(KkugiTheme.typography),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            suffixIcon?.let { KkugiIcon(it, contentDescription = null, size = size.sideIconSize) }
        }
    }
}

/** 아이콘만 있는 버튼. 기본은 앱바용 `Ghost`다. 읽어 줄 이름 [contentDescription]이 꼭 필요하다(규격 7.5). */
@Composable
fun KkugiIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: KkugiButtonSize = KkugiButtonSize.Medium,
    variant: KkugiButtonVariant = KkugiButtonVariant.Ghost,
    enabled: Boolean = true,
) {
    ButtonContainer(
        onClick = onClick,
        modifier = modifier,
        size = size,
        variant = variant,
        enabled = enabled,
        loading = false,
        contentPadding = PaddingValues(size.iconOnlyPadding),
        minWidth = size.height,
        expandLayoutToTouchTarget = true,
    ) {
        KkugiIcon(icon, contentDescription = contentDescription, size = size.iconOnlySize)
    }
}

@Composable
private fun ButtonContainer(
    onClick: () -> Unit,
    modifier: Modifier,
    size: KkugiButtonSize,
    variant: KkugiButtonVariant,
    enabled: Boolean,
    loading: Boolean,
    contentPadding: PaddingValues,
    minWidth: Dp,
    expandLayoutToTouchTarget: Boolean,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val colors = variant.colors(KkugiTheme.colors)
    val shape = size.shape()
    val background by animateColorAsState(
        targetValue =
            when {
                !enabled -> colors.disabledBackground
                pressed || loading -> colors.pressedBackground
                else -> colors.background
            },
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = "buttonBackground",
    )
    val contentColor = if (enabled) colors.content else KkugiTheme.colors.fgDisabled
    Box(
        modifier =
            modifier
                .then(if (expandLayoutToTouchTarget) Modifier.minimumInteractiveComponentSize() else Modifier)
                .pressScale(interactionSource, enabled && !loading)
                .heightIn(min = size.height)
                .defaultMinSize(minWidth = minWidth)
                .focusRing(interactionSource, shape)
                .clip(shape)
                .background(background, shape)
                .then(if (colors.border != null) Modifier.border(1.dp, colors.border, shape) else Modifier)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled && !loading,
                    role = Role.Button,
                    onClick = onClick,
                ).padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(size.sideIconSize),
                    color = contentColor,
                    strokeWidth = 2.dp,
                )
            } else {
                content()
            }
        }
    }
}

private fun KkugiButtonSize.shape(): Shape =
    when (this) {
        KkugiButtonSize.Large -> RoundedCornerShape(KkugiRadius.r3)
        KkugiButtonSize.Medium, KkugiButtonSize.Small -> RoundedCornerShape(KkugiRadius.r2)
        KkugiButtonSize.XSmall -> CircleShape
    }

// SEED action-button: large는 t6, medium·small은 t4, xsmall은 t3. 모두 Bold
private fun KkugiButtonSize.textStyle(typography: KkugiTypography): TextStyle =
    when (this) {
        KkugiButtonSize.Large -> typography.t6
        KkugiButtonSize.Medium, KkugiButtonSize.Small -> typography.t4
        KkugiButtonSize.XSmall -> typography.t3
    }.copy(fontWeight = FontWeight.Bold)

private class ButtonColors(
    val background: Color,
    val pressedBackground: Color,
    val disabledBackground: Color,
    val content: Color,
    val border: Color? = null,
)

private fun KkugiButtonVariant.colors(c: KkugiColors): ButtonColors =
    when (this) {
        KkugiButtonVariant.BrandSolid ->
            ButtonColors(c.bgBrandSolidButton, c.bgBrandSolidButtonPressed, c.bgDisabled, c.staticWhite)
        KkugiButtonVariant.NeutralWeak ->
            ButtonColors(c.bgNeutralWeak, c.bgNeutralWeakPressed, c.bgDisabled, c.fgNeutral)
        KkugiButtonVariant.NeutralOutline ->
            ButtonColors(Color.Transparent, c.bgTransparentPressed, Color.Transparent, c.fgNeutral, border = c.strokeNeutralMuted)
        KkugiButtonVariant.NeutralSolid ->
            ButtonColors(c.bgNeutralSolid, c.bgNeutralSolidPressed, c.bgDisabled, c.staticWhite)
        KkugiButtonVariant.CriticalSolid ->
            ButtonColors(c.bgCriticalSolid, c.bgCriticalSolidPressed, c.bgDisabled, c.staticWhite)
        KkugiButtonVariant.Ghost ->
            ButtonColors(Color.Transparent, c.bgTransparentPressed, Color.Transparent, c.fgNeutral)
    }
