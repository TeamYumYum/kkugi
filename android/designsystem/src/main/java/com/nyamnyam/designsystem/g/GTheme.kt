package com.nyamnyam.designsystem.g

import androidx.compose.foundation.LocalIndication
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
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
    val heroGrid = Color(C.HERO_GRID)
    val scrim = Color(C.SCRIM)
    val transparent = Color(C.TRANSPARENT)
    val kakao = Color(C.KAKAO)
    val kakaoInk = Color(C.KAKAO_INK)
    val google = Color(C.GOOGLE)
    val cameraBackground = Color(C.CAMERA_BACKGROUND)
    val trophyInk = Color(C.TROPHY_INK)
    val trophySoft = Color(C.TROPHY_SOFT)
    val disabledButton = Color(C.DISABLED_BUTTON)
    val outline = Color(C.OUTLINE)
    val controlBorder = Color(C.CONTROL_BORDER)
    val track = Color(C.TRACK)
    val captureShadow = Color(C.CAPTURE_SHADOW)
    val pressOverlay = Color(C.TEXT).copy(alpha = C.PRESS_ALPHA)
    val cardShadow = Color(C.TEXT).copy(alpha = C.CARD_SHADOW_ALPHA)

    /** `.t3` #495057 */
    val subtleText = Color(C.SUBTLE_TEXT)

    /** `.cells i` 빈 칸 #DCE3EA */
    val cellEmpty = Color(C.CELL_EMPTY)

    /** W8 주 표시 원 #FF8FAB */
    val weekMark = Color(C.WEEK_MARK)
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

    /** 누르는 영역의 최소 크기. G 부품은 레이아웃을 키우지 않고 Compose 히트 테스트가 이만큼 넓힌다 */
    val touchTarget = D.TOUCH_TARGET.dp
    val buttonHeight = D.BUTTON_HEIGHT.dp
    val buttonHeightSmall = D.BUTTON_HEIGHT_SMALL.dp
    val inputHeight = D.INPUT_HEIGHT.dp
    val characterSmall = D.CHARACTER_SMALL.dp
    val characterHero = D.CHARACTER_HERO.dp
    val bottomSpace = D.BOTTOM_SPACE.dp
    val chipHeight = D.CHIP_HEIGHT.dp
    val appBarHeight = D.APP_BAR_HEIGHT.dp
    val tabBarHeight = D.TAB_HEIGHT.dp
    val tabBarMarginHorizontal = D.TAB_MARGIN_H.dp
    val tabBarMarginBottom = D.TAB_MARGIN_BOTTOM.dp
    val tabBarInset = tabBarHeight + tabBarMarginBottom + D.TAB_CONTENT_GAP.dp
}

@Immutable
class GRadius {
    val card = D.CARD_RADIUS.dp
    val button = D.BUTTON_RADIUS.dp
    val field = D.FIELD_RADIUS.dp
    val sheet = D.SHEET_RADIUS.dp
    val chip = D.CHIP_RADIUS.dp
    val hero = D.HERO_RADIUS.dp
    val banner = D.BANNER_RADIUS.dp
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

/** CSS line-height처럼 줄 높이의 남는 공간을 위아래에 반씩 붙인다. 첫 줄 위와 마지막 줄 아래도 자르지 않는다 */
private val CssLineHeight =
    LineHeightStyle(alignment = LineHeightStyle.Alignment.Center, trim = LineHeightStyle.Trim.None)

/** `.scr`의 기본값: Noto Sans KR, 줄 높이 1.45배, 자간 -0.01em */
internal fun gTextStyle(
    size: Float,
    weight: FontWeight = FontWeight.Normal,
    lineHeight: Float = T.LINE_HEIGHT,
    letterSpacing: Float = T.LETTER_SPACING,
) = TextStyle(
    fontFamily = GFontFamily,
    fontSize = size.sp,
    lineHeight = lineHeight.em,
    letterSpacing = letterSpacing.em,
    fontWeight = weight,
    lineHeightStyle = CssLineHeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
)

/** HTML `.num`: 고정폭 숫자와 자간 -0.02em. 크기와 굵기는 그대로 둔다 */
fun TextStyle.gNum(): TextStyle = copy(fontFeatureSettings = "tnum", letterSpacing = T.TIGHT_LETTER_SPACING.em)

@Immutable
class GTypography {
    private fun style(
        size: Int,
        weight: FontWeight = FontWeight.Normal,
    ) = gTextStyle(size.toFloat(), weight)

    val caption = style(T.CAPTION)
    val label = style(T.LABEL, FontWeight.SemiBold)
    val body = style(T.BODY)
    val input = style(T.INPUT)
    val sheetTitle = style(T.SHEET_TITLE, FontWeight.Bold)
    val button = style(T.BUTTON, FontWeight.Bold)

    /** M5 보조 버튼 `height:44px;font-size:13px` */
    val buttonSmall = style(T.BUTTON_SMALL, FontWeight.Bold)

    /** `.nv b` 15px 700 */
    val appBar = style(T.APP_BAR, FontWeight.Bold)
    val section = style(T.SECTION, FontWeight.Bold)
    val title = style(T.TITLE, FontWeight.Bold)
    val hero = style(T.HERO, FontWeight.ExtraBold)
    val display = style(T.DISPLAY, FontWeight.ExtraBold).gNum()
    val number = style(T.TITLE, FontWeight.ExtraBold).gNum()
    val streak = style(T.STREAK, FontWeight.Black).gNum()

    /** `.h` 21px 800, 줄 높이 1.35, 자간 -0.02em. 화면마다 크기만 바꿔 쓴다(`copy(fontSize = 24.sp)`) */
    val heading = gTextStyle(T.HEADING.toFloat(), FontWeight.ExtraBold, T.HEADING_LINE_HEIGHT, T.TIGHT_LETTER_SPACING)

    /** `.lbl` 12px 500. 색은 [GColors.muted]를 함께 쓴다 */
    val lbl = style(T.LABEL, FontWeight.Medium)

    /** `.chip` 12.5px 600 */
    val chip = gTextStyle(T.CHIP, FontWeight.SemiBold)

    /** `.bub` 12.5px */
    val bubble = gTextStyle(T.CHIP)

    /** `.kw`, `.stat` 12px 600 */
    val tag = style(T.LABEL, FontWeight.SemiBold)

    /** `.banner` 12px */
    val small = style(T.LABEL)

    /** `.opt` 14px */
    val option = style(T.OPTION)

    /** `.tab` 10px 600 */
    val tabLabel = style(T.TAB_LABEL, FontWeight.SemiBold)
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

/**
 * 시안 1px이 실제 몇 dp인지. 시안 G의 폰 목업은 화면 폭이 302px이고, 실제 폰을 줄여 그린 것이다.
 * Android 폰의 기본 폭 360dp에 맞춰 360 ÷ 302 ≈ 1.2를 쓴다. 기기와 상관없이 같은 값이라
 * 모든 폰에서 글자와 버튼의 실제 크기가 같다(Material Design의 dp 기준). 가장 좁은 폰에서도 시안 폭을 넘지 않는다.
 */
const val G_DESIGN_SCALE: Float = 1.2f

/** 바깥 [GTheme]이 이미 [G_DESIGN_SCALE]을 적용했는지. 시트처럼 G 테마 안에서 G 테마를 다시 열어도 한 번만 키운다 */
private val LocalGScaleApplied = staticCompositionLocalOf { false }

/**
 * G 테마. Material 테마 위에 전역 규칙을 덮는다.
 * - 크기: 안쪽의 dp와 sp를 [G_DESIGN_SCALE]배로 키운다. 화면 코드와 토큰은 시안 px 숫자를 그대로 쓴다.
 *   사용자의 글자 크기 설정(fontScale)과 화면 크기 설정은 그 위에 그대로 적용된다.
 * - 누를 때: Material 물결 대신 [GPressIndication](모양대로 #1F2328 8%)을 [LocalIndication]으로 준다.
 * - 터치 영역: 보이는 크기는 HTML 그대로 두고 Material의 48dp 레이아웃 확장을 끈다.
 *   누르는 영역은 Compose 히트 테스트가 `ViewConfiguration.minimumTouchTargetSize`(48dp)까지 레이아웃 밖으로 넓힌다.
 * - 글자: [GTypography]의 CSS식 줄 높이.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GTheme(content: @Composable () -> Unit) {
    val colors = LocalGColors.current
    val type = LocalGTypography.current
    val outer = LocalDensity.current
    val density =
        if (LocalGScaleApplied.current) outer else Density(density = outer.density * G_DESIGN_SCALE, fontScale = outer.fontScale)
    CompositionLocalProvider(
        LocalDensity provides density,
        LocalGScaleApplied provides true,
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
        ) {
            // MaterialTheme이 LocalIndication에 물결을 넣으므로 그 안쪽에서 다시 덮는다
            CompositionLocalProvider(
                LocalIndication provides GPressIndication(),
                LocalRippleConfiguration provides null,
                LocalMinimumInteractiveComponentSize provides Dp.Unspecified,
                content = content,
            )
        }
    }
}
