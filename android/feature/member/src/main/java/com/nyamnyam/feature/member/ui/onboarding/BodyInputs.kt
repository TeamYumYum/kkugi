package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.BirthDate
import com.nyamnyam.feature.member.data.model.errorOrNull
import java.time.LocalDate
import java.time.ZoneId

// 온보딩과 프로필 화면이 함께 쓰는 입력 정리와 생년월일 시트 검사.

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

/** 시트와 저장에서 같은 규칙과 문구를 쓴다. 날짜 기준은 한국 시간이다. */
internal fun birthDateSheetError(
    text: String,
    today: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul")),
): String? = BirthDate.check(text, today).errorOrNull()?.let(OnboardingTexts::birthDateError)
