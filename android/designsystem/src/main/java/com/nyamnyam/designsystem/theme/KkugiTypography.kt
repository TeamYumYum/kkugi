package com.nyamnyam.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.nyamnyam.core.designsystem.KkugiTypeTokens
import com.nyamnyam.designsystem.R

/** Pretendard. 굵기는 Regular 400, Medium 500, Bold 700 세 가지만 번들한다(규격 2.2, 결정 7). */
val Pretendard =
    FontFamily(
        Font(R.font.pretendard_regular, FontWeight(KkugiTypeTokens.WEIGHT_REGULAR)),
        Font(R.font.pretendard_medium, FontWeight(KkugiTypeTokens.WEIGHT_MEDIUM)),
        Font(R.font.pretendard_bold, FontWeight(KkugiTypeTokens.WEIGHT_BOLD)),
    )

/**
 * 꾸기 글자 크기 단계 t1-t10. 기본 굵기는 Regular이며 필요하면 `copy(fontWeight = FontWeight.Bold)`로 바꾼다.
 * 쓰는 곳은 docs/design-system.md 2.2 표를 따른다. 예: 본문·버튼 t5, 카드 제목 t6, 화면 제목 t9 Bold.
 */
@Immutable
data class KkugiTypography(
    val t1: TextStyle,
    val t2: TextStyle,
    val t3: TextStyle,
    val t4: TextStyle,
    val t5: TextStyle,
    val t6: TextStyle,
    val t7: TextStyle,
    val t8: TextStyle,
    val t9: TextStyle,
    val t10: TextStyle,
)

private fun step(
    step: KkugiTypeTokens.Step,
    weight: Int = KkugiTypeTokens.WEIGHT_REGULAR,
): TextStyle =
    TextStyle(
        fontFamily = Pretendard,
        fontWeight = FontWeight(weight),
        fontSize = step.size.sp,
        lineHeight = step.lineHeight.sp,
    )

internal val DefaultKkugiTypography =
    KkugiTypography(
        t1 = step(KkugiTypeTokens.T1),
        t2 = step(KkugiTypeTokens.T2),
        t3 = step(KkugiTypeTokens.T3),
        t4 = step(KkugiTypeTokens.T4),
        t5 = step(KkugiTypeTokens.T5),
        t6 = step(KkugiTypeTokens.T6),
        t7 = step(KkugiTypeTokens.T7),
        t8 = step(KkugiTypeTokens.T8),
        t9 = step(KkugiTypeTokens.T9),
        t10 = step(KkugiTypeTokens.T10),
    )

/**
 * Material 3 컴포넌트의 글자 슬롯을 꾸기 단계에 대응시킨다. Material 버튼 글자(labelLarge)는 t5 Medium, 본문(bodyLarge)은 t5다.
 * 꾸기에서 쓰지 않는 display 슬롯도 t10으로 맞춰 기본 글꼴이 섞이지 않게 한다.
 * Material 하단 탭은 labelMedium(t4)을 쓰지만 규격의 탭 이름은 t1이므로, 꾸기 하단 탭 바 컴포넌트에서 t1을 직접 지정한다.
 */
internal val KkugiMaterialTypography =
    Typography(
        displayLarge = step(KkugiTypeTokens.T10, KkugiTypeTokens.WEIGHT_BOLD),
        displayMedium = step(KkugiTypeTokens.T10, KkugiTypeTokens.WEIGHT_BOLD),
        displaySmall = step(KkugiTypeTokens.T10, KkugiTypeTokens.WEIGHT_BOLD),
        headlineLarge = step(KkugiTypeTokens.T10, KkugiTypeTokens.WEIGHT_BOLD),
        headlineMedium = step(KkugiTypeTokens.T9, KkugiTypeTokens.WEIGHT_BOLD),
        headlineSmall = step(KkugiTypeTokens.T8, KkugiTypeTokens.WEIGHT_BOLD),
        titleLarge = step(KkugiTypeTokens.T8, KkugiTypeTokens.WEIGHT_BOLD),
        titleMedium = step(KkugiTypeTokens.T6, KkugiTypeTokens.WEIGHT_BOLD),
        titleSmall = step(KkugiTypeTokens.T5, KkugiTypeTokens.WEIGHT_MEDIUM),
        bodyLarge = step(KkugiTypeTokens.T5),
        bodyMedium = step(KkugiTypeTokens.T4),
        bodySmall = step(KkugiTypeTokens.T3),
        labelLarge = step(KkugiTypeTokens.T5, KkugiTypeTokens.WEIGHT_MEDIUM),
        labelMedium = step(KkugiTypeTokens.T4, KkugiTypeTokens.WEIGHT_MEDIUM),
        labelSmall = step(KkugiTypeTokens.T1, KkugiTypeTokens.WEIGHT_MEDIUM),
    )

/** 칼로리·무게처럼 나란히 비교하는 숫자에 고정폭 숫자를 켠다(규격 2.2). */
fun TextStyle.tabularNumbers(): TextStyle = copy(fontFeatureSettings = "tnum")

internal val LocalKkugiTypography = staticCompositionLocalOf { DefaultKkugiTypography }
