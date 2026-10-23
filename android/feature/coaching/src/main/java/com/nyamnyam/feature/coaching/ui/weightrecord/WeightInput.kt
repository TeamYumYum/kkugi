package com.nyamnyam.feature.coaching.ui.weightrecord

import java.math.BigDecimal
import java.math.RoundingMode

/** 체중 입력이 통과하지 못한 이유. 문구는 [WeightRecordTexts]가 만든다. */
enum class WeightError {
    REQUIRED,
    INVALID_FORMAT,
    OUT_OF_RANGE,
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
 * 체중 값 규칙(Q-COACH-15, 모델 문서 1.2). 범위는 입력값 그대로 비교하고(19.995 -> 거절), 반올림은 서버가 한다.
 * 조절기는 0.1kg씩 움직이고 20~300 밖으로 나가지 않는다.
 */
internal object WeightInput {
    val MIN: BigDecimal = BigDecimal("20")
    val MAX: BigDecimal = BigDecimal("300")
    val STEP: BigDecimal = BigDecimal("0.1")

    /** 직접 입력의 최대 글자 수. `250.555`처럼 정수 세 자리와 소수 셋째 자리까지 받는다(온보딩 몸무게와 같다) */
    private const val MAX_CHARS = 7

    /** 숫자와 첫 번째 소수점만 남긴다. 글자를 거르기만 하고, 규칙 확인은 확정할 때 한다. */
    fun filter(text: String): String {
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
        return builder.take(MAX_CHARS).toString()
    }

    fun parse(text: String): WeightParse {
        if (text.isBlank()) return WeightParse.Error(WeightError.REQUIRED)
        val value = text.toBigDecimalOrNull() ?: return WeightParse.Error(WeightError.INVALID_FORMAT)
        if (value < MIN || value > MAX) return WeightParse.Error(WeightError.OUT_OF_RANGE)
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
