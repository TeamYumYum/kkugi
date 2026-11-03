package com.nyamnyam.feature.home.ui.widget

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/** 자정 알람(플랜 S15P31E101-456 T8-T11). 깨우지 않는 10분 창 알람 하나이고, 정확한 알람은 쓰지 않는다 */
@RunWith(RobolectricTestRunner::class)
class AlarmManagerHomeWidgetMidnightSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))

    /** 한국 2026-11-02 23:50 */
    private val now = Instant.parse("2026-11-02T14:50:00Z")
    private val trigger = Instant.parse("2026-11-02T15:00:30Z")

    @After
    fun tearDown() = ShadowAlarmManager.setCanScheduleExactAlarms(true)

    /** T8: 다음 자정 00:00:30부터 10분 창의 RTC 알람 하나 */
    @Test
    fun schedulesWindowAlarm() {
        scheduler(now).schedule()

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.RTC, alarm.getType())
        assertEquals(trigger.toEpochMilli(), alarm.triggerAtMs)
        assertEquals(WINDOW_MS, alarm.windowLengthMs)
        assertFalse(alarm.isAllowWhileIdle)
    }

    /** T9: 정확한 알람을 쓸 수 있어도 없어도 같은 창 알람이다 */
    @Test
    fun neverUsesExactAlarm() {
        for (allowed in listOf(true, false)) {
            ShadowAlarmManager.setCanScheduleExactAlarms(allowed)
            scheduler(now).cancel()
            scheduler(now).schedule()

            val alarm = alarms.scheduledAlarms.single()
            assertEquals(WINDOW_MS, alarm.windowLengthMs)
            assertEquals(AlarmManager.RTC, alarm.getType())
        }
    }

    /** T10: 다시 걸면 알람은 하나이고 시각은 마지막 값이다 */
    @Test
    fun rescheduleKeepsSingleAlarm() {
        scheduler(now).schedule()
        scheduler(Instant.parse("2026-11-02T15:00:40Z")).schedule()

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(Instant.parse("2026-11-03T15:00:30Z").toEpochMilli(), alarm.triggerAtMs)
    }

    /** T11: 취소하면 알람이 없다 */
    @Test
    fun cancelRemovesAlarm() {
        scheduler(now).schedule()

        scheduler(now).cancel()

        assertTrue(alarms.scheduledAlarms.isEmpty())
    }

    private fun scheduler(at: Instant) = AlarmManagerHomeWidgetMidnightScheduler(context, Clock.fixed(at, ZoneOffset.UTC))

    private companion object {
        const val WINDOW_MS = 600_000L
    }
}
