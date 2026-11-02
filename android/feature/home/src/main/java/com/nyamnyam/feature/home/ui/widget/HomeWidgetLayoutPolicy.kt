package com.nyamnyam.feature.home.ui.widget

/** 위젯 배치 단계(플랜 S15P31E101-448 D13, docs/design-system.md 6.5) */
enum class HomeWidgetTier {
    /** 모든 요소를 보인다 */
    FULL,

    /** 막대와 스트릭 줄을 뺀다 */
    COMPACT,

    /** 칸 이름도 빼고 숫자와 버튼만 남긴다 */
    MINIMAL,
}

/**
 * 위젯 높이와 시스템 글자 배율로 배치 단계를 고른다. 런처마다 칸 높이가 다르고, 글자를 키운 회원도 숫자가 잘리지 않아야 하기 때문이다.
 * 글자를 12sp 아래로 줄이는 대신 단계를 낮춘다.
 */
object HomeWidgetLayoutPolicy {
    /** 이 높이(dp) 이상이면 모든 요소가 들어간다 */
    const val TALL_ENOUGH_DP = 150f

    /** 이 글자 배율 이하면 모든 요소가 들어간다 */
    const val FONT_SCALE_LIMIT = 1.15f

    /** 최소 단계에서 숫자의 실제 높이를 제한한다. 글자 크기는 12sp 아래로 내리지 않는다. */
    fun numberSp(
        tier: HomeWidgetTier,
        fontScale: Float,
        normalSp: Int,
    ): Int = if (tier == HomeWidgetTier.MINIMAL) maxOf(12, (24f / fontScale).toInt()) else normalSp

    fun tierOf(
        heightDp: Float,
        fontScale: Float,
    ): HomeWidgetTier {
        val tallEnough = heightDp >= TALL_ENOUGH_DP
        val fontFits = fontScale <= FONT_SCALE_LIMIT
        return when {
            tallEnough && fontFits -> HomeWidgetTier.FULL
            tallEnough || fontFits -> HomeWidgetTier.COMPACT
            else -> HomeWidgetTier.MINIMAL
        }
    }
}
