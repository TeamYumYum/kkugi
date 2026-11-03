package com.nyamnyam.feature.home.ui.widget

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** 다음 자정 알람 시각(플랜 S15P31E101-456 T1-T4). 한국 시간 00:00:30이다 */
class HomeWidgetMidnightTest {
    /** T1: 23:50이면 다음 날 00:00:30 */
    @Test
    fun nextTriggerBeforeMidnight() {
        assertEquals(
            Instant.parse("2026-11-02T15:00:30Z"),
            HomeWidgetMidnight.nextTrigger(Instant.parse("2026-11-02T14:50:00Z")),
        )
    }

    /** T2: 자정은 지났지만 여유 30초 전이면 같은 날 00:00:30 */
    @Test
    fun nextTriggerJustAfterMidnight() {
        assertEquals(
            Instant.parse("2026-11-02T15:00:30Z"),
            HomeWidgetMidnight.nextTrigger(Instant.parse("2026-11-02T15:00:10Z")),
        )
    }

    /** T3: 00:00:30 정각과 그 뒤면 다음 날 */
    @Test
    fun nextTriggerAfterMargin() {
        assertEquals(
            Instant.parse("2026-11-03T15:00:30Z"),
            HomeWidgetMidnight.nextTrigger(Instant.parse("2026-11-02T15:00:30Z")),
        )
        assertEquals(
            Instant.parse("2026-11-03T15:00:30Z"),
            HomeWidgetMidnight.nextTrigger(Instant.parse("2026-11-02T15:05:00Z")),
        )
    }

    /** T4: 기기 시간대가 달라도 한국 자정이다 */
    @Test
    fun ignoresDeviceZone() {
        val original = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("America/New_York"))
            assertEquals(
                Instant.parse("2026-11-02T15:00:30Z"),
                HomeWidgetMidnight.nextTrigger(Instant.parse("2026-11-02T14:50:00Z")),
            )
        } finally {
            TimeZone.setDefault(original)
        }
    }
}
