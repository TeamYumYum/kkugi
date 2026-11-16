package com.nyamnyam.feature.member.ui.onboarding

import com.nyamnyam.feature.member.data.model.BirthDate
import com.nyamnyam.feature.member.data.model.errorOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class BirthDateSheetErrorTest {
    private val today = LocalDate.of(2026, 11, 16)

    @Test
    fun sheetAndSaveUseSameReasons() {
        listOf("", "20250", "20250230", "18991231", "20261117", "20200101").forEach { input ->
            val error = checkNotNull(BirthDate.check(input, today).errorOrNull())
            assertEquals(OnboardingTexts.birthDateError(error), birthDateSheetError(input, today))
        }
    }

    @Test
    fun acceptsEarliestDateLeapDayAndFourteenthBirthday() {
        listOf("19000101", "20000229", "20121116").forEach { assertNull(birthDateSheetError(it, today)) }
        assertEquals("만 14세 이상만 가입할 수 있어요", birthDateSheetError("20121117", today))
        assertEquals("없는 날짜예요. 다시 확인해 주세요", birthDateSheetError("19000229", today))
    }
}
