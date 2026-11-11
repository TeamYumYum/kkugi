package com.nyamnyam.feature.coaching.ui.weightrecord

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

// 플랜 T17. 목록과 안내 문구.
class WeightRecordTextsTest {
    @Test
    fun formatsDateAndWeight() {
        assertEquals("10월 7일 (수)", WeightRecordTexts.dateLabel(LocalDate.of(2026, 10, 7)))
        assertEquals("10월 7일 수요일", WeightRecordTexts.dateSpoken(LocalDate.of(2026, 10, 7)))
        assertEquals("67.6kg", WeightRecordTexts.weightKg(BigDecimal("67.60")))
        assertEquals("68.0kg", WeightRecordTexts.weightKg(BigDecimal("68")))
        assertEquals("67.6킬로그램", WeightRecordTexts.weightSpoken(BigDecimal("67.6")))
    }

    @Test
    fun notices() {
        assertEquals("오늘 기록 67.6kg을 바꿔요", WeightRecordTexts.replaceNotice(BigDecimal("67.6")))
        assertEquals("20kg 이상 300kg 이하로 입력해 주세요", WeightRecordTexts.inputError(WeightError.OUT_OF_RANGE))
        assertEquals("체중을 입력해 주세요", WeightRecordTexts.inputError(WeightError.REQUIRED))
        assertEquals(WeightRecordTexts.inputError(WeightError.OUT_OF_RANGE), WeightRecordTexts.saveError(WeightSaveError.OUT_OF_RANGE))
        assertEquals("기기 날짜가 맞는지 확인해 주세요. 오늘 날짜로만 기록할 수 있어요", WeightRecordTexts.saveError(WeightSaveError.DATE_IN_FUTURE))
    }

    /** 626 T10. 화면에는 완료 버튼이 없다. 숫자 편집 안내는 키보드의 완료 키를 가리킨다 */
    @Test
    fun editingHintPointsAtKeyboard() {
        assertEquals("키보드의 완료(✓)를 눌러요", WeightRecordTexts.EDITING_HINT)
        // 두 줄이 되면 기록 버튼이 밀린다. 예전 안내("입력한 뒤 완료를 눌러 주세요", 16자)보다 길어지지 않게 한다
        assertTrue(WeightRecordTexts.EDITING_HINT.length <= 16)
    }
}
