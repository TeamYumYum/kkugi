package com.nyamnyam.core.designsystem

/**
 * 꾸기 글자 크기 단계. 값은 docs/design-system.md 2.2의 크기와 줄 높이이며 단위는 sp다.
 * t11-t14는 쓰지 않으므로 두지 않는다. 글꼴(Pretendard)과 굵기는 :designsystem이 정한다.
 */
object KkugiTypeTokens {
    class Step(
        val size: Int,
        val lineHeight: Int,
    )

    val T1 = Step(size = 11, lineHeight = 15)
    val T2 = Step(size = 12, lineHeight = 16)
    val T3 = Step(size = 13, lineHeight = 18)
    val T4 = Step(size = 14, lineHeight = 19)
    val T5 = Step(size = 16, lineHeight = 22)
    val T6 = Step(size = 18, lineHeight = 24)
    val T7 = Step(size = 20, lineHeight = 27)
    val T8 = Step(size = 22, lineHeight = 30)
    val T9 = Step(size = 24, lineHeight = 32)
    val T10 = Step(size = 26, lineHeight = 35)

    // 굵기는 Regular 400, Medium 500, Bold 700 세 가지만 쓴다
    const val WEIGHT_REGULAR: Int = 400
    const val WEIGHT_MEDIUM: Int = 500
    const val WEIGHT_BOLD: Int = 700
}
