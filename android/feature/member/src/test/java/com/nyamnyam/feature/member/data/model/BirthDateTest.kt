package com.nyamnyam.feature.member.data.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** 생년월일 규칙. 예시는 모델 문서 1.1과 같다(오늘이 2026-10-19일 때). */
class BirthDateTest {
    private val today = LocalDate.of(2026, 10, 19)

    @Test
    fun acceptsFourteenAndOlder() {
        assertEquals(InputCheck.Valid(LocalDate.of(2012, 10, 19)), BirthDate.check("20121019", today))
        assertEquals(InputCheck.Invalid(BirthDateError.TOO_YOUNG), BirthDate.check("20121020", today))
        assertEquals(InputCheck.Invalid(BirthDateError.FUTURE), BirthDate.check("20270101", today))
    }

    /** 서버와 같이 1900-01-01부터 받는다 */
    @Test
    fun beforeEarliestIsTooEarly() {
        assertEquals(InputCheck.Invalid(BirthDateError.TOO_EARLY), BirthDate.check("18991231", today))
        assertEquals(InputCheck.Valid(LocalDate.of(1900, 1, 1)), BirthDate.check("19000101", today))
    }

    @Test
    fun rejectsNonexistentDateAndShortInput() {
        assertEquals(InputCheck.Invalid(BirthDateError.NONEXISTENT_DATE), BirthDate.check("19980231", today))
        assertEquals(InputCheck.Invalid(BirthDateError.INVALID_FORMAT), BirthDate.check("1998031", today))
        assertEquals(InputCheck.Invalid(BirthDateError.REQUIRED), BirthDate.check("", today))
    }
}
