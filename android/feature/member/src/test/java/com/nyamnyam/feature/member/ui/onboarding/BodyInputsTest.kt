package com.nyamnyam.feature.member.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 키·몸무게는 치는 순간 자릿수를 막고, 시트에서 범위 오류를 바로 보인다(S15P31E101-741) */
class BodyInputsTest {
    @Test
    fun decimalInputLimitsIntegerAndFractionDigits() {
        assertEquals("123", decimalInput("1234567"))
        assertEquals("70.55", decimalInput("70.555"))
        assertEquals("70.55", decimalInput("7a0.5.55"))
        assertEquals("175.", decimalInput("175."))
        assertEquals(".5", decimalInput(".5"))
    }

    @Test
    fun weightInputKeepsOneDecimalLikeWeightRecord() {
        assertEquals("70.5", weightInput("70.55"))
        assertEquals("300", weightInput("3001"))
    }

    @Test
    fun limitMessagesTellWhatWasWrong() {
        assertEquals("250cm까지 적을 수 있어요", OnboardingTexts.heightInputLimit("1705"))
        assertEquals("소수 둘째 자리까지 적을 수 있어요", OnboardingTexts.heightInputLimit("170.555"))
        assertEquals("300kg까지 적을 수 있어요", OnboardingTexts.weightInputLimit("6505"))
        assertEquals("소수 첫째 자리까지 적을 수 있어요", OnboardingTexts.weightInputLimit("65.55"))
        assertEquals("숫자와 소수점만 적을 수 있어요", OnboardingTexts.weightInputLimit("65a"))
        assertNull(OnboardingTexts.heightInputLimit("170.5"))
    }

    @Test
    fun sheetErrorsShowRangeWhileTypingButNotForBlank() {
        assertNull(heightSheetError(""))
        assertNull(heightSheetError("175.5"))
        assertEquals("100~250cm 사이로 입력해 주세요", heightSheetError("99"))
        assertNull(weightSheetError("70.55"))
        assertEquals("20~300kg 사이로 입력해 주세요", weightSheetError("19.99"))
        assertEquals("숫자로 입력해 주세요", weightSheetError("."))
    }
}
