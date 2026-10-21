package com.nyamnyam.feature.home.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** 플랜 S15P31E101-194 T12~T14, T21. 홈 문구가 값에 따라 바르게 바뀌는지 확인한다(REQ-HOME-02·06, REQ-GROWTH-01). */
class HomeTextsTest {
    @Test
    fun streakLabels() {
        assertEquals("오늘 시작", HomeTexts.dietStreakValue(0))
        assertEquals("7일째", HomeTexts.dietStreakValue(7))
        assertEquals("이번 주 시작", HomeTexts.workoutStreakValue(0))
        assertEquals("2주째", HomeTexts.workoutStreakValue(2))
        assertEquals("식단 스트릭 7일째", HomeTexts.streakDescription(HomeTexts.DIET_STREAK_LABEL, HomeTexts.dietStreakValue(7)))
    }

    @Test
    fun offlineBanner() {
        // 기기 시간대를 UTC로 두어, 기기 시간대로 시각을 정하는 잘못된 구현이 한국 시간대 PC에서 우연히 통과하지 않게 한다
        val deviceZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val loadedAt = Instant.parse("2026-10-21T03:05:00Z")
            assertEquals("12:05 기준", HomeTexts.offlineStamp(loadedAt))
            assertEquals("12:05 기준 정보예요. 식사 기록은 연결된 뒤에 할 수 있어요.", HomeTexts.offlineBanner(loadedAt))
        } finally {
            TimeZone.setDefault(deviceZone)
        }

        assertEquals(HomeTexts.NO_CONNECTION, HomeTexts.offlineBanner(null))
        assertFalse(HomeTexts.offlineBanner(null).contains("기준"))
    }

    @Test
    fun caloriePlaceholder() {
        assertEquals("—", HomeTexts.CALORIE_PLACEHOLDER)
        assertEquals("오늘 칼로리 요약은 준비 중이에요", HomeTexts.CALORIE_PLACEHOLDER_DESCRIPTION)
    }

    @Test
    fun refreshActionLabel() {
        assertEquals("새로고침", HomeTexts.REFRESH_ACTION)
    }
}
