package com.nyamnyam.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.nyamnyam.core.designsystem.KkugiColorTokens

/**
 * 화면에서 쓰는 꾸기 색. 이름은 docs/design-system.md 2.1의 용도 토큰을 camelCase로 옮겼다.
 * 화면 코드는 `KkugiTheme.colors.fgNeutral`처럼 용도 이름으로만 쓰고 hex 값을 직접 적지 않는다(규격 1장 원칙 3).
 */
@Immutable
data class KkugiColors(
    val fgNeutral: Color,
    val fgNeutralMuted: Color,
    val fgNeutralSubtle: Color,
    val fgPlaceholder: Color,
    val fgDisabled: Color,
    val fgBrand: Color,
    val fgBrandContrast: Color,
    val fgPositive: Color,
    val fgInformative: Color,
    val fgCritical: Color,
    val bgLayerDefault: Color,
    val bgLayerFloating: Color,
    val bgLayerBasement: Color,
    val bgNeutralWeak: Color,
    val bgBrandSolid: Color,
    val bgBrandSolidButton: Color,
    val bgBrandWeak: Color,
    val bgPositiveSolid: Color,
    val bgPositiveWeak: Color,
    val bgInformativeSolid: Color,
    val bgInformativeWeak: Color,
    val bgWarningSolid: Color,
    val bgWarningWeak: Color,
    val bgCriticalSolid: Color,
    val strokeNeutralMuted: Color,
    val strokeNeutralWeak: Color,
    val strokeBrandSolid: Color,
    val staticWhite: Color,
    val nutrientCarb: Color,
    val nutrientProtein: Color,
    val nutrientFat: Color,
    val nutrientCarbTrack: Color,
    val nutrientProteinTrack: Color,
    val nutrientFatTrack: Color,
    val bgBrandSolidButtonPressed: Color,
    val bgNeutralSolid: Color,
    val bgNeutralSolidPressed: Color,
    val bgNeutralWeakPressed: Color,
    val bgCriticalSolidPressed: Color,
    val bgTransparentPressed: Color,
    val bgDisabled: Color,
    val strokeNeutralContrast: Color,
    val strokeFocusRing: Color,
    val bgBrandSolidPressed: Color,
    val bgNeutralWeakAlpha: Color,
    val bgNeutralWeakAlphaPressed: Color,
    val strokeNeutralSubtle: Color,
    val paletteGray100: Color,
    val paletteGray600: Color,
    val fgWarning: Color,
    val fgInformativeContrast: Color,
    val fgPositiveContrast: Color,
    val fgWarningContrast: Color,
    val fgOnWarningSolid: Color,
    val strokeBrandWeak: Color,
    val strokeInformativeWeak: Color,
    val bgOverlay: Color,
    val skeletonShimmer: Color,
    val shadowBubble: Color,
)

internal val LightKkugiColors =
    KkugiColors(
        fgNeutral = Color(KkugiColorTokens.FG_NEUTRAL),
        fgNeutralMuted = Color(KkugiColorTokens.FG_NEUTRAL_MUTED),
        fgNeutralSubtle = Color(KkugiColorTokens.FG_NEUTRAL_SUBTLE),
        fgPlaceholder = Color(KkugiColorTokens.FG_PLACEHOLDER),
        fgDisabled = Color(KkugiColorTokens.FG_DISABLED),
        fgBrand = Color(KkugiColorTokens.FG_BRAND),
        fgBrandContrast = Color(KkugiColorTokens.FG_BRAND_CONTRAST),
        fgPositive = Color(KkugiColorTokens.FG_POSITIVE),
        fgInformative = Color(KkugiColorTokens.FG_INFORMATIVE),
        fgCritical = Color(KkugiColorTokens.FG_CRITICAL),
        bgLayerDefault = Color(KkugiColorTokens.BG_LAYER_DEFAULT),
        bgLayerFloating = Color(KkugiColorTokens.BG_LAYER_FLOATING),
        bgLayerBasement = Color(KkugiColorTokens.BG_LAYER_BASEMENT),
        bgNeutralWeak = Color(KkugiColorTokens.BG_NEUTRAL_WEAK),
        bgBrandSolid = Color(KkugiColorTokens.BG_BRAND_SOLID),
        bgBrandSolidButton = Color(KkugiColorTokens.BG_BRAND_SOLID_BUTTON),
        bgBrandWeak = Color(KkugiColorTokens.BG_BRAND_WEAK),
        bgPositiveSolid = Color(KkugiColorTokens.BG_POSITIVE_SOLID),
        bgPositiveWeak = Color(KkugiColorTokens.BG_POSITIVE_WEAK),
        bgInformativeSolid = Color(KkugiColorTokens.BG_INFORMATIVE_SOLID),
        bgInformativeWeak = Color(KkugiColorTokens.BG_INFORMATIVE_WEAK),
        bgWarningSolid = Color(KkugiColorTokens.BG_WARNING_SOLID),
        bgWarningWeak = Color(KkugiColorTokens.BG_WARNING_WEAK),
        bgCriticalSolid = Color(KkugiColorTokens.BG_CRITICAL_SOLID),
        strokeNeutralMuted = Color(KkugiColorTokens.STROKE_NEUTRAL_MUTED),
        strokeNeutralWeak = Color(KkugiColorTokens.STROKE_NEUTRAL_WEAK),
        strokeBrandSolid = Color(KkugiColorTokens.STROKE_BRAND_SOLID),
        staticWhite = Color(KkugiColorTokens.STATIC_WHITE),
        nutrientCarb = Color(KkugiColorTokens.NUTRIENT_CARB),
        nutrientProtein = Color(KkugiColorTokens.NUTRIENT_PROTEIN),
        nutrientFat = Color(KkugiColorTokens.NUTRIENT_FAT),
        nutrientCarbTrack = Color(KkugiColorTokens.NUTRIENT_CARB_TRACK),
        nutrientProteinTrack = Color(KkugiColorTokens.NUTRIENT_PROTEIN_TRACK),
        nutrientFatTrack = Color(KkugiColorTokens.NUTRIENT_FAT_TRACK),
        bgBrandSolidButtonPressed = Color(KkugiColorTokens.BG_BRAND_SOLID_BUTTON_PRESSED),
        bgNeutralSolid = Color(KkugiColorTokens.BG_NEUTRAL_SOLID),
        bgNeutralSolidPressed = Color(KkugiColorTokens.BG_NEUTRAL_SOLID_PRESSED),
        bgNeutralWeakPressed = Color(KkugiColorTokens.BG_NEUTRAL_WEAK_PRESSED),
        bgCriticalSolidPressed = Color(KkugiColorTokens.BG_CRITICAL_SOLID_PRESSED),
        bgTransparentPressed = Color(KkugiColorTokens.BG_TRANSPARENT_PRESSED),
        bgDisabled = Color(KkugiColorTokens.BG_DISABLED),
        strokeNeutralContrast = Color(KkugiColorTokens.STROKE_NEUTRAL_CONTRAST),
        strokeFocusRing = Color(KkugiColorTokens.STROKE_FOCUS_RING),
        bgBrandSolidPressed = Color(KkugiColorTokens.BG_BRAND_SOLID_PRESSED),
        bgNeutralWeakAlpha = Color(KkugiColorTokens.BG_NEUTRAL_WEAK_ALPHA),
        bgNeutralWeakAlphaPressed = Color(KkugiColorTokens.BG_NEUTRAL_WEAK_ALPHA_PRESSED),
        strokeNeutralSubtle = Color(KkugiColorTokens.STROKE_NEUTRAL_SUBTLE),
        paletteGray100 = Color(KkugiColorTokens.PALETTE_GRAY_100),
        paletteGray600 = Color(KkugiColorTokens.PALETTE_GRAY_600),
        fgWarning = Color(KkugiColorTokens.FG_WARNING),
        fgInformativeContrast = Color(KkugiColorTokens.FG_INFORMATIVE_CONTRAST),
        fgPositiveContrast = Color(KkugiColorTokens.FG_POSITIVE_CONTRAST),
        fgWarningContrast = Color(KkugiColorTokens.FG_WARNING_CONTRAST),
        fgOnWarningSolid = Color(KkugiColorTokens.FG_ON_WARNING_SOLID),
        strokeBrandWeak = Color(KkugiColorTokens.STROKE_BRAND_WEAK),
        strokeInformativeWeak = Color(KkugiColorTokens.STROKE_INFORMATIVE_WEAK),
        bgOverlay = Color(KkugiColorTokens.BG_OVERLAY),
        skeletonShimmer = Color(KkugiColorTokens.SKELETON_SHIMMER),
        shadowBubble = Color(KkugiColorTokens.SHADOW_BUBBLE),
    )

/**
 * Material 3 컴포넌트가 꾸기 색을 쓰도록 연결한다. 라이트 고정이다(결정 8).
 * surface 계열을 모두 지정해 Material 기본 보라 톤이 섞이지 않게 한다.
 *
 * Material은 버튼과 진행 막대·체크·스위치에 같은 primary를 쓴다. 규격은 주 버튼만 `#E14D00`, 진행 막대·선택 표시는
 * `#FF6600`으로 나누므로(결정 1), 글자 대비가 걸린 버튼 쪽에 맞춰 primary를 `#E14D00`으로 둔다.
 * 진행 막대·선택 표시는 공통 컴포넌트에서 `bgBrandSolid`를 직접 지정한다. 칩·하단 탭의 선택 표시(secondaryContainer)는
 * 연한 주황으로 두고, 정확한 모양은 공통 컴포넌트에서 정한다.
 */
internal fun kkugiColorScheme(colors: KkugiColors): ColorScheme =
    lightColorScheme(
        primary = colors.bgBrandSolidButton,
        onPrimary = colors.staticWhite,
        primaryContainer = colors.bgBrandWeak,
        onPrimaryContainer = colors.fgBrand,
        inversePrimary = colors.bgBrandSolid,
        secondary = colors.bgBrandSolid,
        onSecondary = colors.staticWhite,
        secondaryContainer = colors.bgBrandWeak,
        onSecondaryContainer = colors.fgBrand,
        tertiary = colors.bgInformativeSolid,
        onTertiary = colors.staticWhite,
        tertiaryContainer = colors.bgInformativeWeak,
        onTertiaryContainer = colors.fgInformative,
        background = colors.bgLayerDefault,
        onBackground = colors.fgNeutral,
        surface = colors.bgLayerDefault,
        onSurface = colors.fgNeutral,
        surfaceVariant = colors.bgNeutralWeak,
        onSurfaceVariant = colors.fgNeutralMuted,
        surfaceTint = colors.bgLayerDefault,
        surfaceBright = colors.bgLayerDefault,
        surfaceDim = colors.bgLayerBasement,
        surfaceContainerLowest = colors.bgLayerDefault,
        surfaceContainerLow = colors.bgLayerDefault,
        surfaceContainer = colors.bgLayerFloating,
        // 대화상자·메뉴는 떠 있는 흰 면(bg-layer-floating), 채운 입력창·채운 카드는 회색 면(bg-neutral-weak)
        surfaceContainerHigh = colors.bgLayerFloating,
        surfaceContainerHighest = colors.bgNeutralWeak,
        // 스낵바. 규격에 반전 색 토큰이 없어 기본 글자색 면 위 흰 글자로 둔다. 공통 컴포넌트에서 다시 정한다
        inverseSurface = colors.fgNeutral,
        inverseOnSurface = colors.bgLayerDefault,
        outline = colors.strokeNeutralWeak,
        outlineVariant = colors.strokeNeutralMuted,
        error = colors.fgCritical,
        onError = colors.staticWhite,
    )

internal val LocalKkugiColors = staticCompositionLocalOf { LightKkugiColors }
