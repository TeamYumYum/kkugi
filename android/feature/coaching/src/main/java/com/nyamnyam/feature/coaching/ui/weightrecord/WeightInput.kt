package com.nyamnyam.feature.coaching.ui.weightrecord

import java.math.BigDecimal
import java.math.RoundingMode

/** 체중 입력이 통과하지 못한 이유. 문구는 [WeightRecordTexts]가 만든다. */
enum class WeightError {
    REQUIRED,
    INVALID_FORMAT,
    OUT_OF_RANGE,
    TOO_MANY_DECIMALS,

    /** 정수 세 자리를 넘게 쳐서 입력에서 걸렀다(S15P31E101-741) */
    TOO_MANY_DIGITS,
}

/** 직접 입력한 글자를 확인한 결과. */
sealed interface WeightParse {
    data class Valid(
        val value: BigDecimal,
    ) : WeightParse

    data class Error(
        val error: WeightError,
    ) : WeightParse
}

/**
 * 체중 직접 입력은 소수 첫째 자리까지만 받는다. 범위는 입력값 그대로 먼저 비교한다(19.995 -> 범위 오류).
 * 조절기는 0.1kg씩 움직이고 20~300 밖으로 나가지 않는다.
 */
internal object WeightInput {
    val MIN: BigDecimal = BigDecimal("20")
    val MAX: BigDecimal = BigDecimal("300")
    val STEP: BigDecimal = BigDecimal("0.1")

    /** 정수 세 자리(최대 300)와 소수 첫째 자리까지만 입력에 남긴다. 넘는 글자는 치는 순간 버린다(S15P31E101-741) */
    private const val INTEGER_DIGITS = 3
    private const val FRACTION_DIGITS = 1

    /** 숫자와 첫 번째 소수점만 남기고 자릿수를 넘는 글자를 버린다. 범위 확인은 확정할 때 한다. */
    fun filter(text: String): String {
        val kept = text.filter { it.isDigit() || it == '.' }
        val dot = kept.indexOf('.')
        if (dot < 0) return kept.take(INTEGER_DIGITS)
        val fraction = kept.substring(dot + 1).filter(Char::isDigit).take(FRACTION_DIGITS)
        return kept.take(dot).take(INTEGER_DIGITS) + "." + fraction
    }

    /** 걸러지기 전 입력이 무엇을 넘었는지. 무엇을 잘못 적었는지 하나씩 알리려고 쓴다(S15P31E101-741) */
    fun limitError(raw: String): WeightError? {
        if (raw.any { !it.isDigit() && it != '.' } || raw.count { it == '.' } > 1) return WeightError.INVALID_FORMAT
        val dot = raw.indexOf('.')
        val integer = if (dot < 0) raw else raw.substring(0, dot)
        val fraction = if (dot < 0) "" else raw.substring(dot + 1)
        return when {
            fraction.length > FRACTION_DIGITS -> WeightError.TOO_MANY_DECIMALS
            integer.length > INTEGER_DIGITS -> WeightError.TOO_MANY_DIGITS
            else -> null
        }
    }

    fun parse(text: String): WeightParse {
        if (text.isBlank()) return WeightParse.Error(WeightError.REQUIRED)
        val value = text.toBigDecimalOrNull() ?: return WeightParse.Error(WeightError.INVALID_FORMAT)
        if (value < MIN || value > MAX) return WeightParse.Error(WeightError.OUT_OF_RANGE)
        if (value.scale() > 1) return WeightParse.Error(WeightError.TOO_MANY_DECIMALS)
        return WeightParse.Valid(value)
    }

    /** 0.1kg 올리거나 내린 뒤 소수 첫째 자리로 맞춘다. 범위 끝에서는 그 자리에 멈춘다. */
    fun step(
        value: BigDecimal,
        up: Boolean,
    ): BigDecimal {
        val moved = if (up) value.add(STEP) else value.subtract(STEP)
        return moved.setScale(1, RoundingMode.HALF_UP).coerceIn(MIN, MAX).setScale(1, RoundingMode.UNNECESSARY)
    }

    fun canDecrease(value: BigDecimal): Boolean = value > MIN

    fun canIncrease(value: BigDecimal): Boolean = value < MAX

    /** 조절기와 목록에 보일 모양. 끝의 0은 지우되 소수 첫째 자리는 남긴다. `68.00` -> `68.0`, `67.65` -> `67.65` */
    fun display(value: BigDecimal): String {
        val trimmed = value.stripTrailingZeros()
        return (if (trimmed.scale() < 1) trimmed.setScale(1) else trimmed).toPlainString()
    }
}
