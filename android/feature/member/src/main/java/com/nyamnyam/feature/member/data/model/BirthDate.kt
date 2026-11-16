package com.nyamnyam.feature.member.data.model

import java.time.DateTimeException
import java.time.LocalDate
import java.time.Period

/** 생년월일이 규칙에 맞지 않는 이유. */
enum class BirthDateError {
    REQUIRED,

    /** 숫자 8자리가 아니다 */
    INVALID_FORMAT,

    /** 달력에 없는 날짜다(예: 2월 31일) */
    NONEXISTENT_DATE,

    /** 1900-01-01보다 이르다 */
    TOO_EARLY,

    FUTURE,

    /** 오늘 기준 만 14세 미만이다 */
    TOO_YOUNG,
}

/**
 * 생년월일. 화면에서는 숫자 8자리(`19980314`)로 받는다. 1900-01-01 이후이고, 미래가 아니고, 한국 시간 오늘 기준 만 14세 이상이다
 * (Q-MEMBER-04·12, REQ-NF-06, 서버 `BirthDate`). 만 나이는 서버와 같이 [Period]로 센다.
 */
object BirthDate {
    const val DIGITS = 8
    const val MIN_AGE = 14
    val EARLIEST: LocalDate = LocalDate.of(1900, 1, 1)

    /**
     * @param digits 숫자만 남긴 입력
     * @param today 호출자가 정한 한국 시간 오늘
     */
    fun check(
        digits: String,
        today: LocalDate,
    ): InputCheck<LocalDate, BirthDateError> {
        if (digits.isEmpty()) return InputCheck.Invalid(BirthDateError.REQUIRED)
        if (digits.length != DIGITS || !digits.all(Char::isDigit)) return InputCheck.Invalid(BirthDateError.INVALID_FORMAT)
        val date = parse(digits) ?: return InputCheck.Invalid(BirthDateError.NONEXISTENT_DATE)
        return when {
            date.isBefore(EARLIEST) -> InputCheck.Invalid(BirthDateError.TOO_EARLY)
            date.isAfter(today) -> InputCheck.Invalid(BirthDateError.FUTURE)
            Period.between(date, today).years < MIN_AGE -> InputCheck.Invalid(BirthDateError.TOO_YOUNG)
            else -> InputCheck.Valid(date)
        }
    }

    private fun parse(digits: String): LocalDate? {
        if (digits.length != DIGITS || !digits.all(Char::isDigit)) return null
        return try {
            LocalDate.of(digits.substring(0, 4).toInt(), digits.substring(4, 6).toInt(), digits.substring(6, 8).toInt())
        } catch (e: DateTimeException) {
            null
        }
    }
}
