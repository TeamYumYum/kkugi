package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.BirthDate

// 온보딩과 프로필 화면이 함께 쓰는 입력 정리. 글자를 거르기만 하고, 규칙 확인은 "다음"이나 "저장하기"를 누를 때 한다.

/** 키·몸무게 입력의 최대 글자 수. `250.555`처럼 정수 세 자리와 소수 셋째 자리까지 받고, 저장할 때 둘째 자리로 반올림한다 */
private const val DECIMAL_INPUT_MAX = 7

/** 숫자와 첫 번째 소수점만 남긴다. */
internal fun decimalInput(text: String): String {
    val builder = StringBuilder()
    var hasDot = false
    for (char in text) {
        when {
            char.isDigit() -> builder.append(char)
            char == '.' && !hasDot -> {
                builder.append(char)
                hasDot = true
            }
        }
    }
    return builder.take(DECIMAL_INPUT_MAX).toString()
}

/** 생년월일은 숫자만 남기고 8자리까지 받는다. 점은 화면이 넣어 보여 준다([BirthDateVisualTransformation]). */
internal fun birthDateInput(text: String): String = text.filter(Char::isDigit).take(BirthDate.DIGITS)
