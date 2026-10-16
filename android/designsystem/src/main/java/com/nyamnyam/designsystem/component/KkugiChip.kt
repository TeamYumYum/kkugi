package com.nyamnyam.designsystem.component

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.designsystem.icon.KkugiIcon
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.designsystem.theme.KkugiColors
import com.nyamnyam.designsystem.theme.KkugiMotion
import com.nyamnyam.designsystem.theme.KkugiTheme

/** 글자 양옆 안쪽 여백. 앞 아이콘이 있으면 아이콘 왼쪽에도 같은 값이 들어간다. SEED chip에는 gap이 없고 이 여백이 간격을 만든다 */
private val CHIP_LABEL_PADDING = 6.dp

/** 비활성 칩은 테두리와 글자를 포함한 칩 전체를 이 투명도로 그린다(규격 1) */
private const val CHIP_DISABLED_ALPHA = 0.5f

/**
 * 칩 크기(규격 1). 높이, 안쪽 여백, 최소 너비, 앞 아이콘 크기는 SEED chip 값이다. large(40)는 쓰지 않는다.
 * 보이는 높이가 48보다 작아도 누르는 영역은 48dp로 넓어진다(규격 7.2).
 */
enum class KkugiChipSize(
    internal val height: Dp,
    internal val rootPadding: Dp,
    internal val minWidth: Dp,
    internal val prefixIconSize: Dp,
) {
    /** 32. 줄바꿈 묶음 안 보조 선택, 웹 관리자 필터 */
    Small(32.dp, 6.dp, 44.dp, 14.dp),

    /** 36. 폰 선택 칩의 기본 크기 */
    Medium(36.dp, 8.dp, 48.dp, 16.dp),
}

/** 칩 변형(규격 1). solid(미사용)는 만들지 않는다. */
enum class KkugiChipVariant {
    /** 기본. 여러 개 고르기. 선택하면 어두운 면에 흰 글자가 된다(알레르기, 장소, 필터) */
    OutlineStrong,

    /** 동작용 칩(추천 질문, 직접 찾기). 선택하면 연한 회색 면에 진한 테두리가 된다 */
    OutlineWeak,
}

/**
 * 꾸기 칩. 예: `KkugiChip("땅콩", selected = selected, onClick = { selected = !selected })`
 * 여러 개를 고르는 칩은 기본 역할(체크박스)을 쓰고, 하나만 고르는 묶음은 [role]에 `Role.RadioButton`을 넘기며
 * 그 묶음을 `Modifier.selectableGroup()`이 붙은 줄에 담는다.
 * 동작용 칩(추천 질문, 직접 찾기)은 [selected]를 false로 두고 [role]에 `Role.Button`을 넘겨 버튼으로 읽히게 한다.
 * 비활성이면 칩 전체가 반투명해지고 눌리지 않는다.
 */
@Composable
fun KkugiChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: KkugiChipSize = KkugiChipSize.Medium,
    variant: KkugiChipVariant = KkugiChipVariant.OutlineStrong,
    enabled: Boolean = true,
    @DrawableRes prefixIcon: Int? = null,
    role: Role = Role.Checkbox,
) {
    ChipSurface(
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        colors = chipColors(KkugiTheme.colors, variant, selected),
        height = size.height,
        minWidth = size.minWidth,
        rootPadding = size.rootPadding,
        enabled = enabled,
        role = role,
    ) {
        prefixIcon?.let {
            KkugiIcon(
                icon = it,
                contentDescription = null,
                modifier = Modifier.padding(start = CHIP_LABEL_PADDING),
                size = size.prefixIconSize,
            )
        }
        ChipLabel(text)
    }
}

/**
 * 꾸기 칩 탭. 가로로 스크롤되는 한 줄 탭이며 하나만 선택된다(규격 1-b, 식사 검색·운동 종류·성장 화면).
 * 화면 끝까지 닿는 줄이라 좌우 16dp는 스크롤 안쪽 여백으로 둔다. 예: `KkugiChipTabs(listOf("전체", "한식"), index, onSelect = { index = it })`
 */
@Composable
fun KkugiChipTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = KkugiTheme.spacing
    Row(
        modifier =
            modifier
                .horizontalScroll(rememberScrollState())
                .selectableGroup()
                .padding(horizontal = spacing.globalGutter),
        horizontalArrangement = Arrangement.spacedBy(spacing.betweenChips),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, tab ->
            val selected = index == selectedIndex
            ChipSurface(
                selected = selected,
                onClick = { onSelect(index) },
                modifier = Modifier,
                colors = chipTabColors(KkugiTheme.colors, selected),
                height = KkugiChipSize.Medium.height,
                minWidth = KkugiChipSize.Medium.minWidth,
                rootPadding = KkugiChipSize.Medium.rootPadding,
                enabled = true,
                role = Role.Tab,
            ) {
                ChipLabel(tab)
            }
        }
    }
}

/** 칩과 칩 탭이 함께 쓰는 바탕. 색 전환, 눌림 크기, 선택 의미, 터치 영역을 여기서 처리한다. */
@Composable
private fun ChipSurface(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier,
    colors: ChipColors,
    height: Dp,
    minWidth: Dp,
    rootPadding: Dp,
    enabled: Boolean,
    role: Role,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val background by chipColorAsState(if (pressed) colors.pressedBackground else colors.background, "chipBackground")
    val borderColor by chipColorAsState(colors.border ?: Color.Transparent, "chipBorder")
    val contentColor by chipColorAsState(colors.content, "chipContent")
    Row(
        modifier =
            modifier
                .alpha(if (enabled) 1f else CHIP_DISABLED_ALPHA)
                .pressScale(interactionSource, enabled)
                .heightIn(min = height)
                .defaultMinSize(minWidth = minWidth)
                .focusRing(interactionSource, CircleShape)
                .clip(CircleShape)
                .background(background, CircleShape)
                .then(if (colors.border != null) Modifier.border(1.dp, borderColor, CircleShape) else Modifier)
                .chipSelectable(selected, onClick, enabled, role, interactionSource)
                .padding(horizontal = rootPadding),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

@Composable
private fun ChipLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(horizontal = CHIP_LABEL_PADDING),
        style = KkugiTheme.typography.t4.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * 역할에 맞는 접근성 정보를 붙인다. 체크박스는 켜고 끄는 의미, 버튼은 누르는 의미, 라디오·탭은 선택 의미다.
 * 눌림 표시는 칩이 직접 그리므로 물결(indication)은 쓰지 않는다.
 */
private fun Modifier.chipSelectable(
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    role: Role,
    interactionSource: MutableInteractionSource,
): Modifier =
    when (role) {
        Role.Checkbox ->
            toggleable(
                value = selected,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = role,
                onValueChange = { onClick() },
            )
        Role.Button ->
            clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = role,
                onClick = onClick,
            )
        else ->
            selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = role,
                onClick = onClick,
            )
    }

/** 색 전환은 150ms easing(규격 0) */
@Composable
private fun chipColorAsState(
    target: Color,
    label: String,
): State<Color> =
    animateColorAsState(
        targetValue = target,
        animationSpec = tween(KkugiMotion.D3, easing = KkugiMotion.easing),
        label = label,
    )

private class ChipColors(
    val background: Color,
    val pressedBackground: Color,
    val content: Color,
    val border: Color? = null,
)

// 규격 1 상태 표. 비활성은 색을 바꾸지 않고 칩 전체 투명도로 처리한다
private fun chipColors(
    c: KkugiColors,
    variant: KkugiChipVariant,
    selected: Boolean,
): ChipColors =
    when (variant) {
        KkugiChipVariant.OutlineStrong ->
            if (selected) {
                ChipColors(c.bgNeutralSolid, c.bgNeutralSolidPressed, c.staticWhite, border = c.strokeNeutralMuted)
            } else {
                ChipColors(Color.Transparent, c.bgTransparentPressed, c.fgNeutral, border = c.strokeNeutralMuted)
            }
        KkugiChipVariant.OutlineWeak ->
            if (selected) {
                ChipColors(c.bgNeutralWeak, c.bgNeutralWeakPressed, c.fgNeutral, border = c.strokeNeutralContrast)
            } else {
                ChipColors(Color.Transparent, c.bgTransparentPressed, c.fgNeutral, border = c.strokeNeutralMuted)
            }
    }

// 규격 1-b neutralSolid. 테두리가 없다
private fun chipTabColors(
    c: KkugiColors,
    selected: Boolean,
): ChipColors =
    if (selected) {
        ChipColors(c.bgNeutralSolid, c.bgNeutralSolidPressed, c.staticWhite)
    } else {
        ChipColors(c.bgNeutralWeakAlpha, c.bgNeutralWeakAlphaPressed, c.fgNeutral)
    }

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiChipPreview() {
    KkugiTheme {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiChip(text = "땅콩", selected = false, onClick = {})
                KkugiChip(text = "우유", selected = true, onClick = {})
                KkugiChip(text = "비활성", selected = false, onClick = {}, enabled = false)
                KkugiChip(text = "비활성 선택", selected = true, onClick = {}, enabled = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiChip(text = "땅콩", selected = false, onClick = {}, size = KkugiChipSize.Small)
                KkugiChip(text = "우유", selected = true, onClick = {}, size = KkugiChipSize.Small)
                KkugiChip(text = "비활성", selected = false, onClick = {}, size = KkugiChipSize.Small, enabled = false)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KkugiChip(
                    text = "직접 찾기",
                    selected = false,
                    onClick = {},
                    variant = KkugiChipVariant.OutlineWeak,
                    prefixIcon = KkugiIcons.magnifyingglass,
                    role = Role.Button,
                )
                KkugiChip(
                    text = "추천 질문",
                    selected = false,
                    onClick = {},
                    variant = KkugiChipVariant.OutlineWeak,
                    role = Role.Button,
                )
                KkugiChip(text = "선택됨", selected = true, onClick = {}, variant = KkugiChipVariant.OutlineWeak)
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 360)
@Composable
private fun KkugiChipTabsPreview() {
    KkugiTheme {
        var selectedIndex by remember { mutableIntStateOf(1) }
        KkugiChipTabs(
            tabs = listOf("전체", "한식", "중식", "양식", "일식", "분식", "디저트"),
            selectedIndex = selectedIndex,
            onSelect = { selectedIndex = it },
            modifier = Modifier.padding(vertical = 8.dp),
        )
    }
}
