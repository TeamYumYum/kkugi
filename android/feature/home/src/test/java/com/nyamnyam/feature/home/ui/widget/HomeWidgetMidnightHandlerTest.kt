package com.nyamnyam.feature.home.ui.widget

import android.content.Intent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 자정 알람·시각 변경 처리(플랜 S15P31E101-456 T12-T14, T16). 알람을 먼저 다시 걸고 위젯을 다시 그린다 */
class HomeWidgetMidnightHandlerTest {
    private val calls = mutableListOf<String>()
    private val scheduler =
        object : HomeWidgetMidnightScheduler {
            override fun schedule() {
                calls += "schedule"
            }

            override fun cancel() {
                calls += "cancel"
            }
        }

    /** T12: 자정 알람이면 알람을 다시 건 뒤 다시 그린다 */
    @Test
    fun alarmRefreshesAndReschedules() =
        runTest {
            assertTrue(handler().handle(HomeWidgetMidnightHandler.ACTION_MIDNIGHT))
            assertEquals(listOf("schedule", "update"), calls)
        }

    /** T13: 시계·시간대 변경도 같다 */
    @Test
    fun timeChangeRefreshesAndReschedules() =
        runTest {
            assertTrue(handler().handle(Intent.ACTION_TIME_CHANGED))
            assertTrue(handler().handle(Intent.ACTION_TIMEZONE_CHANGED))
            assertEquals(listOf("schedule", "update", "schedule", "update"), calls)
        }

    /** T14: 다른 동작은 아무것도 하지 않는다 */
    @Test
    fun ignoresUnknownAction() =
        runTest {
            assertFalse(handler().handle(Intent.ACTION_DATE_CHANGED))
            assertFalse(handler().handle(null))
            assertTrue(calls.isEmpty())
        }

    /** T16: 다시 그리기가 실패해도 알람은 다시 걸리고 예외가 밖으로 나가지 않는다 */
    @Test
    fun reschedulesEvenWhenRefreshFails() =
        runTest {
            assertTrue(handler(updateError = IllegalStateException("glance")).handle(HomeWidgetMidnightHandler.ACTION_MIDNIGHT))
            assertEquals(listOf("schedule", "update"), calls)
        }

    /** T17(리뷰 U1): 위젯이 없으면 시각 변경이나 남은 알람을 받아도 알람을 취소하고 다시 그리지 않는다 */
    @Test
    fun noWidgetCancelsAlarm() =
        runTest {
            assertTrue(handler(hasWidget = false).handle(Intent.ACTION_TIME_CHANGED))
            assertTrue(handler(hasWidget = false).handle(HomeWidgetMidnightHandler.ACTION_MIDNIGHT))
            assertEquals(listOf("cancel", "cancel"), calls)
        }

    private fun handler(
        updateError: Exception? = null,
        hasWidget: Boolean = true,
    ) = HomeWidgetMidnightHandler(
        scheduler,
        object : HomeWidgetUpdater {
            override fun requestUpdate() = Unit

            override suspend fun updateNow() {
                calls += "update"
                updateError?.let { throw it }
            }

            override suspend fun clearAndUpdate() = Unit

            override suspend fun resumeAfterSignIn() = Unit
        },
        { hasWidget },
    )
}
