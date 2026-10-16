package com.nyamnyam.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nyamnyam.core.designsystem.KkugiMotionTokens
import com.nyamnyam.core.designsystem.KkugiRadiusTokens
import com.nyamnyam.core.designsystem.KkugiSpacingTokens

/** 꾸기 간격(dp). 화면 코드는 `KkugiTheme.spacing.x4`처럼 쓴다. 값은 docs/design-system.md 2.3이다. */
object KkugiSpacing {
    val x1: Dp = KkugiSpacingTokens.X1.dp
    val x2: Dp = KkugiSpacingTokens.X2.dp
    val x3: Dp = KkugiSpacingTokens.X3.dp
    val x4: Dp = KkugiSpacingTokens.X4.dp
    val x5: Dp = KkugiSpacingTokens.X5.dp
    val x6: Dp = KkugiSpacingTokens.X6.dp
    val x7: Dp = KkugiSpacingTokens.X7.dp
    val x8: Dp = KkugiSpacingTokens.X8.dp
    val x9: Dp = KkugiSpacingTokens.X9.dp
    val x10: Dp = KkugiSpacingTokens.X10.dp
    val x12: Dp = KkugiSpacingTokens.X12.dp
    val x13: Dp = KkugiSpacingTokens.X13.dp
    val x14: Dp = KkugiSpacingTokens.X14.dp
    val x16: Dp = KkugiSpacingTokens.X16.dp

    /** 화면 좌우 여백 */
    val globalGutter: Dp = KkugiSpacingTokens.GLOBAL_GUTTER.dp

    /** 칩 사이 */
    val betweenChips: Dp = KkugiSpacingTokens.BETWEEN_CHIPS.dp

    /** 컴포넌트 사이 기본 */
    val componentDefault: Dp = KkugiSpacingTokens.COMPONENT_DEFAULT.dp

    /** 앱바와 화면 제목 사이 */
    val navToTitle: Dp = KkugiSpacingTokens.NAV_TO_TITLE.dp

    /** 제목과 설명 사이 */
    val betweenText: Dp = KkugiSpacingTokens.BETWEEN_TEXT.dp

    /** 스크롤 끝 여백 */
    val screenBottom: Dp = KkugiSpacingTokens.SCREEN_BOTTOM.dp
}

/** 꾸기 모서리. 값은 docs/design-system.md 2.4다. 원형은 `CircleShape`를 쓴다. */
object KkugiRadius {
    val r1: Dp = KkugiRadiusTokens.R1.dp
    val r2: Dp = KkugiRadiusTokens.R2.dp
    val r3: Dp = KkugiRadiusTokens.R3.dp
    val r4: Dp = KkugiRadiusTokens.R4.dp
    val r5: Dp = KkugiRadiusTokens.R5.dp
    val r6: Dp = KkugiRadiusTokens.R6.dp
}

/** 꾸기 모션. 시간(ms)과 곡선은 docs/design-system.md 5.1이다. */
object KkugiMotion {
    const val D1: Int = KkugiMotionTokens.D1
    const val D2: Int = KkugiMotionTokens.D2
    const val D3: Int = KkugiMotionTokens.D3
    const val D4: Int = KkugiMotionTokens.D4
    const val D5: Int = KkugiMotionTokens.D5
    const val D6: Int = KkugiMotionTokens.D6

    val easing: CubicBezierEasing = cubic(KkugiMotionTokens.EASING)
    val enter: CubicBezierEasing = cubic(KkugiMotionTokens.ENTER)
    val exit: CubicBezierEasing = cubic(KkugiMotionTokens.EXIT)
    val enterExpressive: CubicBezierEasing = cubic(KkugiMotionTokens.ENTER_EXPRESSIVE)

    private fun cubic(points: List<Float>): CubicBezierEasing = CubicBezierEasing(points[0], points[1], points[2], points[3])
}

/**
 * Material 3 컴포넌트가 쓰는 모서리 슬롯을 꾸기 값에 가깝게 맞춘다. Material 1.4 기준으로 카드는 medium(r4 16),
 * 대화상자는 extraLarge(r5 20)라 규격과 같다. 다만 Material 버튼은 이 값과 상관없이 알약 모양이고, 칩은 small(r2 8, 규격은 원형),
 * 바텀시트는 extraLarge(20, 규격은 24)다. 규격과 같은 모양은 공통 컴포넌트에서 직접 지정한다.
 */
internal val KkugiShapes =
    Shapes(
        extraSmall = RoundedCornerShape(KkugiRadius.r1),
        small = RoundedCornerShape(KkugiRadius.r2),
        medium = RoundedCornerShape(KkugiRadius.r4),
        large = RoundedCornerShape(KkugiRadius.r5),
        extraLarge = RoundedCornerShape(KkugiRadius.r5),
    )
