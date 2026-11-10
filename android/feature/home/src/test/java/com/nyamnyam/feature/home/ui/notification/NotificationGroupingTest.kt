package com.nyamnyam.feature.home.ui.notification

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** 플랜 S15P31E101-615 T3·T4. 오늘은 2026-11-11 수요일이다. 이번 주는 11-09 월요일부터다 */
class NotificationGroupingTest {
    private val today = LocalDate.parse("2026-11-11")

    // T3
    @Test
    fun groupsIntoTodayThisWeekAndEarlierKeepingOrder() {
        val items =
            listOf(
                notification(5, "2026-11-11T17:05:00+09:00"),
                notification(4, "2026-11-11T00:10:00+09:00"),
                notification(3, "2026-11-10T09:00:00+09:00"),
                notification(2, "2026-11-09T09:00:00+09:00"),
                notification(1, "2026-11-08T23:59:00+09:00"),
            )

        val sections = NotificationGrouping.sections(items, today)

        assertEquals(listOf("오늘", "이번 주", "이전"), sections.map { it.title })
        assertEquals(listOf(5L, 4L), sections[0].items.map { it.id })
        assertEquals(listOf(3L, 2L), sections[1].items.map { it.id })
        assertEquals(listOf(1L), sections[2].items.map { it.id })
    }

    @Test
    fun usesKoreanDateEvenWhenSentAtIsUtc() {
        // UTC 11-10 15:30은 한국 시간 11-11 00:30이다
        val sections = NotificationGrouping.sections(listOf(notification(1, "2026-11-10T15:30:00Z")), today)

        assertEquals(listOf("오늘"), sections.map { it.title })
    }

    @Test
    fun skipsEmptySections() {
        val sections = NotificationGrouping.sections(listOf(notification(1, "2026-11-01T09:00:00+09:00")), today)

        assertEquals(listOf("이전"), sections.map { it.title })
    }

    // T4
    @Test
    fun formatsTimeByDistance() {
        assertEquals("오후 5:05", NotificationGrouping.timeLabel(notification(1, "2026-11-11T17:05:00+09:00"), today))
        assertEquals("오전 12:10", NotificationGrouping.timeLabel(notification(1, "2026-11-11T00:10:00+09:00"), today))
        assertEquals("오후 12:00", NotificationGrouping.timeLabel(notification(1, "2026-11-11T12:00:00+09:00"), today))
        assertEquals("월요일", NotificationGrouping.timeLabel(notification(1, "2026-11-09T09:00:00+09:00"), today))
        assertEquals("11월 2일", NotificationGrouping.timeLabel(notification(1, "2026-11-02T09:00:00+09:00"), today))
        assertEquals("2025년 12월 31일", NotificationGrouping.timeLabel(notification(1, "2025-12-31T09:00:00+09:00"), today))
    }

    // 리뷰 F5. 기기 시계가 늦어 미래로 보이는 알림은 "오늘" 묶음에 있고 시각으로 적는다
    @Test
    fun futureItemIsTodayWithTime() {
        val future = notification(1, "2026-11-12T08:30:00+09:00")

        assertEquals(listOf("오늘"), NotificationGrouping.sections(listOf(future), today).map { it.title })
        assertEquals("오전 8:30", NotificationGrouping.timeLabel(future, today))
    }
}
