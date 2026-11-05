package com.nyamnyam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 알림 탭 목적지를 경로로 바꾼다(플랜 S15P31E101-461 T14·T15) */
class PushDestinationTest {
    /** T14 */
    @Test
    fun weeklyReportRoute() {
        assertEquals("weekly-report/2026-11-09", PushDestination.routeOf("weekly_report", "2026-11-09"))
        assertTrue(PushDestination.isRoute("weekly-report/2026-11-09"))
    }

    /** T15 */
    @Test
    fun invalidDate_null() {
        assertNull(PushDestination.routeOf("weekly_report", "2026-13-40"))
        assertNull(PushDestination.routeOf("weekly_report", null))
        assertNull(PushDestination.routeOf("other", "2026-11-09"))
        assertNull(PushDestination.routeOf(null, "2026-11-09"))
        assertFalse(PushDestination.isRoute("home"))
        assertFalse(PushDestination.isRoute(null))
    }

    /** T19(리뷰 W3). 화면 재생성 때는 저장한 주간 리포트 경로만 복원하고, 위젯 경로는 복원하지 않는다 */
    @Test
    fun initialRoute_restoredKeepsOnlyWeeklyReportRoute() {
        assertEquals(
            "weekly-report/2026-11-09",
            PushDestination.initialRoute(
                "weekly-report/2026-11-09",
                restored = true,
                fromHistory = false,
                destination = null,
                weekStartDate = null,
            ),
        )
        assertNull(
            PushDestination.initialRoute("meal-photo", restored = true, fromHistory = false, destination = null, weekStartDate = null),
        )
        assertNull(PushDestination.initialRoute(null, restored = true, fromHistory = false, destination = null, weekStartDate = null))
        // 복원이면 Intent의 목적지는 다시 쓰지 않는다
        assertNull(
            PushDestination.initialRoute(
                null,
                restored = true,
                fromHistory = false,
                destination = "weekly_report",
                weekStartDate = "2026-11-09",
            ),
        )
    }

    /** T19(리뷰 W3). 최근 앱 화면에서 다시 열면 이전 알림 Intent를 쓰지 않는다 */
    @Test
    fun initialRoute_fromHistoryIgnoresIntent() {
        assertNull(
            PushDestination.initialRoute(
                null,
                restored = false,
                fromHistory = true,
                destination = "weekly_report",
                weekStartDate = "2026-11-09",
            ),
        )
    }

    /** T19(리뷰 W3). 새로 연 Intent는 목적지로 경로를 만들고, 목적지가 없거나 잘못되면 앱만 연다 */
    @Test
    fun initialRoute_newIntentUsesDestination() {
        assertEquals(
            "weekly-report/2026-11-09",
            PushDestination.initialRoute(
                null,
                restored = false,
                fromHistory = false,
                destination = "weekly_report",
                weekStartDate = "2026-11-09",
            ),
        )
        assertNull(PushDestination.initialRoute(null, restored = false, fromHistory = false, destination = null, weekStartDate = null))
        assertNull(
            PushDestination.initialRoute(null, restored = false, fromHistory = false, destination = "weekly_report", weekStartDate = "x"),
        )
    }

    /** 알림 경로도 위젯과 같은 대기 방식으로 시작 흐름이 끝난 뒤 한 번 연다 */
    @Test
    fun pendingDestinationAcceptsRoute() {
        val pending = PendingWidgetDestination()
        pending.offerRoute(null)
        assertNull(pending.route)

        pending.offerRoute("weekly-report/2026-11-09")
        assertEquals("weekly-report/2026-11-09", pending.route)
    }
}
