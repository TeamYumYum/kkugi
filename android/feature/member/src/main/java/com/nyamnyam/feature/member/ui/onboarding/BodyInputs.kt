package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.BirthDate
import com.nyamnyam.feature.member.data.model.HeightCm
import com.nyamnyam.feature.member.data.model.WeightKg
import com.nyamnyam.feature.member.data.model.errorOrNull
import java.time.LocalDate
import java.time.ZoneId

// 온보딩과 프로필 화면이 함께 쓰는 입력 정리와 생년월일 시트 검사.

/** 키·몸무게는 정수 세 자리(최대 300)까지 받는다. 키는 소수 둘째 자리, 몸무게는 체중 기록과 같은 첫째 자리까지다(S15P31E101-741) */
private const val INTEGER_DIGITS = 3
internal const val HEIGHT_FRACTION_DIGITS = 2
internal const val WEIGHT_FRACTION_DIGITS = 1

/** 키·몸무게 입력이 걸러진 이유 */
internal enum class DecimalLimit { NOT_NUMBER, TOO_MANY_DIGITS, TOO_MANY_DECIMALS }

/** 걸러지기 전 입력이 무엇을 넘었는지. 넘은 것이 없으면 null이다 */
internal fun decimalLimit(
    raw: String,
    fractionDigits: Int,
): DecimalLimit? {
    if (raw.any { !it.isDigit() && it != '.' } || raw.count { it == '.' } > 1) return DecimalLimit.NOT_NUMBER
    val dot = raw.indexOf('.')
    val integer = if (dot < 0) raw else raw.substring(0, dot)
    val fraction = if (dot < 0) "" else raw.substring(dot + 1)
    return when {
        fraction.length > fractionDigits -> DecimalLimit.TOO_MANY_DECIMALS
        integer.length > INTEGER_DIGITS -> DecimalLimit.TOO_MANY_DIGITS
        else -> null
    }
}

/** 몸무게 입력. 체중 기록 화면과 같이 소수 첫째 자리까지만 받는다 */
internal fun weightInput(text: String): String = decimalInput(text, WEIGHT_FRACTION_DIGITS)

/** 숫자와 첫 번째 소수점만 남기고, 정수와 소수 자릿수를 넘는 글자는 버린다. */
internal fun decimalInput(
    text: String,
    fractionDigits: Int = HEIGHT_FRACTION_DIGITS,
): String {
    val kept = text.filter { it.isDigit() || it == '.' }
    val dot = kept.indexOf('.')
    if (dot < 0) return kept.take(INTEGER_DIGITS)
    val fraction = kept.substring(dot + 1).filter(Char::isDigit).take(fractionDigits)
    return kept.take(dot).take(INTEGER_DIGITS) + "." + fraction
}

/** 생년월일은 숫자만 남기고 8자리까지 받는다. 점은 화면이 넣어 보여 준다([BirthDateVisualTransformation]). */
internal fun birthDateInput(text: String): String = text.filter(Char::isDigit).take(BirthDate.DIGITS)

/** 키·몸무게 시트에서 입력하는 동안 보이는 오류. 빈 칸은 확인 버튼만 막고 문구는 띄우지 않는다(S15P31E101-741) */
internal fun heightSheetError(text: String): String? =
    text.takeIf(String::isNotBlank)?.let { HeightCm.check(it).errorOrNull() }?.let(OnboardingTexts::heightError)

internal fun weightSheetError(text: String): String? =
    text
        .takeIf(String::isNotBlank)
        ?.let {
            WeightKg.check(it).errorOrNull()
        }?.let(OnboardingTexts::weightError)

/** 시트와 저장에서 같은 규칙과 문구를 쓴다. 날짜 기준은 한국 시간이다. */
internal fun birthDateSheetError(
    text: String,
    today: LocalDate = LocalDate.now(ZoneId.of("Asia/Seoul")),
): String? = BirthDate.check(text, today).errorOrNull()?.let(OnboardingTexts::birthDateError)
