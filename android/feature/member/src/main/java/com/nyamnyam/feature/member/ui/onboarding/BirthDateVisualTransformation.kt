package com.nyamnyam.feature.member.ui.onboarding

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/**
 * 생년월일 숫자에 점을 넣어 보여 준다. `19980314` -> `1998.03.14`. 값은 숫자 그대로 두므로 커서가 점만큼 뒤처지지 않는다.
 * 점은 다섯째 숫자와 일곱째 숫자 앞에 붙고, 그 숫자가 아직 없으면 붙이지 않는다([OnboardingTexts.birthDateDisplay]).
 */
internal object BirthDateVisualTransformation : VisualTransformation {
    /** 첫 점(연 뒤)과 둘째 점(월 뒤) 앞에 오는 숫자 수 */
    private const val YEAR_DIGITS = 4
    private const val YEAR_MONTH_DIGITS = 6

    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val offsetMapping =
            object : OffsetMapping {
                override fun originalToTransformed(offset: Int): Int =
                    offset + (if (offset > YEAR_DIGITS) 1 else 0) + (if (offset > YEAR_MONTH_DIGITS) 1 else 0)

                override fun transformedToOriginal(offset: Int): Int {
                    // 보이는 글자에서 첫 점은 4번, 둘째 점은 7번 자리다
                    val original =
                        when {
                            offset <= YEAR_DIGITS -> offset
                            offset <= YEAR_MONTH_DIGITS + 1 -> offset - 1
                            else -> offset - 2
                        }
                    return original.coerceIn(0, digits.length)
                }
            }
        return TransformedText(AnnotatedString(OnboardingTexts.birthDateDisplay(digits)), offsetMapping)
    }
}
