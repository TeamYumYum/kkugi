package com.nyamnyam.feature.member.data.model

import java.math.BigDecimal
import java.math.RoundingMode

/** 키나 몸무게가 규칙에 맞지 않는 이유. */
enum class MeasureError {
    REQUIRED,
    INVALID_FORMAT,
    OUT_OF_RANGE,
}

/** 키(cm). 100 이상 250 이하(Q-MEMBER-12). */
object HeightCm {
    val MIN: BigDecimal = BigDecimal("100")
    val MAX: BigDecimal = BigDecimal("250")

    fun check(text: String): InputCheck<BigDecimal, MeasureError> = checkMeasure(text, MIN, MAX)
}

/** 몸무게(kg). 20 이상 300 이하로, Coaching의 체중 기록과 같은 범위다(Q-MEMBER-12, Q-COACH-15). */
object WeightKg {
    val MIN: BigDecimal = BigDecimal("20")
    val MAX: BigDecimal = BigDecimal("300")

    fun check(text: String): InputCheck<BigDecimal, MeasureError> = checkMeasure(text, MIN, MAX)
}

/**
 * 입력값 그대로 범위를 비교한 뒤 소수 둘째 자리로 반올림한다(모델 문서 1.2). 서버와 같은 순서라서 19.995kg은 반올림하면
 * 20.00이 되지만 거절된다.
 */
private fun checkMeasure(
    text: String,
    min: BigDecimal,
    max: BigDecimal,
): InputCheck<BigDecimal, MeasureError> {
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return InputCheck.Invalid(MeasureError.REQUIRED)
    val value = trimmed.toBigDecimalOrNull() ?: return InputCheck.Invalid(MeasureError.INVALID_FORMAT)
    if (value < min || value > max) return InputCheck.Invalid(MeasureError.OUT_OF_RANGE)
    return InputCheck.Valid(value.setScale(2, RoundingMode.HALF_UP))
}
