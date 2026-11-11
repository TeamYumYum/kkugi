package com.nyamnyam.feature.member.ui.my

import com.nyamnyam.feature.member.data.model.HealthGoal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** 마이 화면의 숫자 문구(S15P31E101-624). */
class MyTextsTest {
    @Test
    fun weightChange() {
        val down = MyTexts.weightChange(BigDecimal("63.00"), BigDecimal("62.40"))!!
        assertEquals(WeightDirection.DOWN, down.direction)
        assertEquals("−0.6kg", MyTexts.weightChangeLabel(down))
        assertEquals("가입 때보다 0.6킬로그램 줄었어요", MyTexts.weightChangeSpoken(down))

        val up = MyTexts.weightChange(BigDecimal("63.00"), BigDecimal("64.20"))!!
        assertEquals(WeightDirection.UP, up.direction)
        assertEquals("+1.2kg", MyTexts.weightChangeLabel(up))
        assertEquals("가입 때보다 1.2킬로그램 늘었어요", MyTexts.weightChangeSpoken(up))

        val flat = MyTexts.weightChange(BigDecimal("63.00"), BigDecimal("63.00"))!!
        assertEquals(WeightDirection.FLAT, flat.direction)
        assertEquals("가입 때와 같아요", MyTexts.weightChangeLabel(flat))
        assertEquals("가입 때 63kg", MyTexts.startWeight(BigDecimal("63.00")))
    }

    /** 화면이 소수 한 자리까지만 보이므로 0.1kg보다 작은 차이는 같은 것으로 본다. 지금 체중이 없으면 변화도 없다 */
    @Test
    fun weightChange_roundsAndHandlesMissing() {
        assertEquals(WeightDirection.FLAT, MyTexts.weightChange(BigDecimal("63.00"), BigDecimal("63.04"))!!.direction)
        assertEquals("−10kg", MyTexts.weightChangeLabel(MyTexts.weightChange(BigDecimal("73.00"), BigDecimal("63.00"))!!))
        assertNull(MyTexts.weightChange(BigDecimal("63.00"), null))
    }

    @Test
    fun onTrackFollowsHealthGoal() {
        assertTrue(MyTexts.onTrack(HealthGoal.LOSE, WeightDirection.DOWN))
        assertFalse(MyTexts.onTrack(HealthGoal.LOSE, WeightDirection.UP))
        assertTrue(MyTexts.onTrack(HealthGoal.MAINTAIN, WeightDirection.FLAT))
        assertFalse(MyTexts.onTrack(HealthGoal.MAINTAIN, WeightDirection.DOWN))
        assertTrue(MyTexts.onTrack(HealthGoal.GAIN, WeightDirection.UP))
        assertFalse(MyTexts.onTrack(HealthGoal.GAIN, WeightDirection.FLAT))
    }

    @Test
    fun age() {
        val birth = LocalDate.of(1998, 3, 14)
        assertEquals("만 27세", MyTexts.age(birth, LocalDate.of(2026, 3, 13)))
        assertEquals("만 28세", MyTexts.age(birth, LocalDate.of(2026, 3, 14)))
    }

    @Test
    fun notificationState() {
        assertEquals("기기 설정 · 켜짐", MyTexts.notificationState(true))
        assertEquals("기기 설정 · 꺼짐", MyTexts.notificationState(false))
        assertEquals("기기 설정", MyTexts.notificationState(null))
    }

    @Test
    fun tileNumbers() {
        assertEquals("1,488", MyTexts.kcalNumber(1488))
        assertEquals("—", MyTexts.kcalNumber(null))
        assertEquals("62.4", MyTexts.weightNumber(BigDecimal("62.40")))
        assertEquals("70", MyTexts.weightNumber(BigDecimal("70.00")))
        assertEquals("—", MyTexts.weightNumber(null))
    }
}
