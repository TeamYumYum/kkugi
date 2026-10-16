package com.nyamnyam.core.designsystem

/**
 * 꾸기 간격 토큰. 값은 docs/design-system.md 2.3이며 단위는 dp다. 4 단위 눈금만 둔다.
 * 반 단계(2·6·10·14·18)는 컴포넌트 안쪽 여백에만 쓰므로 용도 이름이 있는 6만 둔다.
 */
object KkugiSpacingTokens {
    const val X1: Int = 4
    const val X2: Int = 8
    const val X3: Int = 12
    const val X4: Int = 16
    const val X5: Int = 20
    const val X6: Int = 24
    const val X7: Int = 28
    const val X8: Int = 32
    const val X9: Int = 36
    const val X10: Int = 40
    const val X12: Int = 48
    const val X13: Int = 52
    const val X14: Int = 56
    const val X16: Int = 64

    const val GLOBAL_GUTTER: Int = 16
    const val BETWEEN_CHIPS: Int = 8
    const val COMPONENT_DEFAULT: Int = 12
    const val NAV_TO_TITLE: Int = 20
    const val BETWEEN_TEXT: Int = 6
    const val SCREEN_BOTTOM: Int = 56
}

/**
 * 꾸기 모서리 토큰. 값은 docs/design-system.md 2.4이며 단위는 dp다. 원형(`full`)은 Compose의 CircleShape를 쓴다.
 */
object KkugiRadiusTokens {
    const val R1: Int = 4
    const val R2: Int = 8
    const val R3: Int = 12
    const val R4: Int = 16
    const val R5: Int = 20
    const val R6: Int = 24
}

/**
 * 꾸기 모션 토큰. 값은 docs/design-system.md 5.1이다. 시간은 ms, 곡선은 cubic-bezier 제어점 x1, y1, x2, y2다.
 */
object KkugiMotionTokens {
    const val D1: Int = 50
    const val D2: Int = 100
    const val D3: Int = 150
    const val D4: Int = 200
    const val D5: Int = 250
    const val D6: Int = 300

    val EASING: List<Float> = listOf(0.35f, 0f, 0.35f, 1f)
    val ENTER: List<Float> = listOf(0f, 0f, 0.15f, 1f)
    val EXIT: List<Float> = listOf(0.35f, 0f, 1f, 1f)
    val ENTER_EXPRESSIVE: List<Float> = listOf(0.03f, 0.4f, 0.1f, 1f)
}
