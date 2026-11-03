package com.nyamnyam.designsystem.g

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nyamnyam.designsystem.R
import com.nyamnyam.core.designsystem.KkugiGColorTokens as C
import com.nyamnyam.core.designsystem.KkugiGDimenTokens as D
import com.nyamnyam.core.designsystem.KkugiGTypeTokens as T

@Immutable
class GColors {
    val background = Color(C.BACKGROUND)
    val surface = Color(C.SURFACE)
    val text = Color(C.TEXT)
    val muted = Color(C.MUTED)
    val line = Color(C.LINE)
    val primary = Color(C.PRIMARY)
    val primaryInk = Color(C.PRIMARY_INK)
    val primarySoft = Color(C.PRIMARY_SOFT)
    val sky = Color(C.SKY)
    val pink = Color(C.PINK)
    val pinkSoft = Color(C.PINK_SOFT)
    val ink = Color(C.INK)
    val neutral = Color(C.NEUTRAL)
    val disabled = Color(C.DISABLED)
    val success = Color(C.SUCCESS)
    val danger = Color(C.DANGER)
    val warning = Color(C.WARNING)
    val carb = Color(C.CARB)
    val protein = Color(C.PROTEIN)
    val fat = Color(C.FAT)
    val grid = Color(C.GRID)
    val scrim = Color(C.SCRIM)
    val transparent = Color(C.TRANSPARENT)
    val kakao = Color(C.KAKAO)
    val kakaoInk = Color(C.KAKAO_INK)
    val google = Color(C.GOOGLE)
    val cameraBackground = Color(C.CAMERA_BACKGROUND)
    val trophyInk = Color(C.TROPHY_INK)
    val trophySoft = Color(C.TROPHY_SOFT)
    val disabledButton = Color(C.DISABLED_BUTTON)
}

@Immutable
class GSpacing {
    val hairline = D.HAIRLINE.dp
    val tiny = D.TINY.dp
    val small = D.SMALL.dp
    val gap = D.COMPONENT_GAP.dp
    val medium = D.MEDIUM.dp
    val gutter = D.GUTTER.dp
    val large = D.LARGE.dp
    val xlarge = D.XLARGE.dp
    val cardPadding = D.CARD_PADDING.dp
    val icon = D.ICON.dp
    val touchTarget = D.TOUCH_TARGET.dp
    val buttonHeight = D.BUTTON_HEIGHT.dp
    val inputHeight = D.INPUT_HEIGHT.dp
    val characterSmall = D.CHARACTER_SMALL.dp
    val characterHero = D.CHARACTER_HERO.dp
    val bottomSpace = D.BOTTOM_SPACE.dp
}

@Immutable
class GRadius {
    val card = D.CARD_RADIUS.dp
    val button = D.BUTTON_RADIUS.dp
    val field = D.FIELD_RADIUS.dp
    val sheet = D.SHEET_RADIUS.dp
    val chip = D.CHIP_RADIUS.dp
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val GFontFamily =
    FontFamily(
        *listOf(400, 500, 600, 700, 800, 900)
            .map { weight ->
                Font(
                    R.font.noto_sans_kr_variable,
                    weight = FontWeight(weight),
                    variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
                )
            }.toTypedArray(),
    )

@Immutable
class GTypography {
    private fun style(
        size: Int,
        weight: FontWeight = FontWeight.Normal,
    ) = TextStyle(
        fontFamily = GFontFamily,
        fontSize = size.sp,
        lineHeight = (size * T.LINE_HEIGHT).sp,
        letterSpacing = (size * T.LETTER_SPACING).sp,
        fontWeight = weight,
    )

    val caption = style(T.CAPTION)
    val label = style(T.LABEL, FontWeight.SemiBold)
    val body = style(T.BODY)
    val input = style(T.INPUT)
    val sheetTitle = style(T.SHEET_TITLE, FontWeight.Bold)
    val button = style(T.BUTTON, FontWeight.Bold)
    val appBar = style(T.APP_BAR, FontWeight.Bold)
    val section = style(T.SECTION, FontWeight.Bold)
    val title = style(T.TITLE, FontWeight.Bold)
    val hero = style(T.HERO, FontWeight.ExtraBold)
    val display = style(T.DISPLAY, FontWeight.ExtraBold).copy(fontFeatureSettings = "tnum")
    val number = style(T.TITLE, FontWeight.ExtraBold).copy(fontFeatureSettings = "tnum")
    val streak = style(T.STREAK, FontWeight.Black).copy(fontFeatureSettings = "tnum")
}

private val LocalGColors = staticCompositionLocalOf { GColors() }
private val LocalGSpacing = staticCompositionLocalOf { GSpacing() }
private val LocalGRadius = staticCompositionLocalOf { GRadius() }
private val LocalGTypography = staticCompositionLocalOf { GTypography() }

/** Production G theme, scoped per migrated screen while KkugiTheme remains available. */
object GTheme {
    val colors: GColors @Composable get() = LocalGColors.current
    val spacing: GSpacing @Composable get() = LocalGSpacing.current
    val radius: GRadius @Composable get() = LocalGRadius.current
    val typography: GTypography @Composable get() = LocalGTypography.current
}

@Composable
fun GTheme(content: @Composable () -> Unit) {
    val colors = LocalGColors.current
    val type = LocalGTypography.current
    CompositionLocalProvider(
        LocalGColors provides colors,
        LocalGSpacing provides LocalGSpacing.current,
        LocalGRadius provides LocalGRadius.current,
        LocalGTypography provides type,
    ) {
        MaterialTheme(
            colorScheme =
                lightColorScheme(
                    primary = colors.primary,
                    onPrimary = colors.surface,
                    primaryContainer = colors.primarySoft,
                    onPrimaryContainer = colors.primaryInk,
                    secondary = colors.pink,
                    background = colors.background,
                    onBackground = colors.text,
                    surface = colors.surface,
                    onSurface = colors.text,
                    onSurfaceVariant = colors.muted,
                    outline = colors.line,
                    error = colors.danger,
                ),
            typography =
                Typography(
                    bodyLarge = type.body,
                    bodyMedium = type.body,
                    bodySmall = type.caption,
                    labelLarge = type.button,
                    labelMedium = type.label,
                    titleLarge = type.title,
                    titleMedium = type.section,
                    titleSmall = type.appBar,
                    headlineLarge = type.hero,
                    displayLarge = type.display,
                ),
            content = content,
        )
    }
}
