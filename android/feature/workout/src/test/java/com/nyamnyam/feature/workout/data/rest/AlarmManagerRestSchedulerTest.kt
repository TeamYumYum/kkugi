package com.nyamnyam.feature.workout.data.rest

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant

/** 플랜 S15P31E101-327 T10-T12, 리뷰 C·F. 앱 전체에 알람 하나이고, 정확한 알람이 거부되면 부정확 알람으로 예약하며, 허용되면 다시 건다 */
@RunWith(RobolectricTestRunner::class)
class AlarmManagerRestSchedulerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val scheduler = AlarmManagerRestScheduler(context)
    private val endsAt = Instant.now().plusSeconds(120)

    @Before
    fun setUp() = RestAlertState.reset()

    @After
    fun tearDown() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        RestAlertState.reset()
    }

    @Test
    fun exactAllowed_setsExactAlarm() {
        ShadowAlarmManager.setCanScheduleExactAlarms(true)

        scheduler.schedule(endsAt)
        scheduler.schedule(endsAt.plusSeconds(30))

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(endsAt.plusSeconds(30).toEpochMilli(), alarm.triggerAtMs)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, alarm.windowLengthMs)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.getType())
        assertTrue(alarm.isAllowWhileIdle)
    }

    @Test
    fun exactDenied_setsInexactAlarm() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        scheduler.schedule(endsAt)

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(endsAt.toEpochMilli(), alarm.triggerAtMs)
        assertEquals(ShadowAlarmManager.WINDOW_HEURISTIC, alarm.windowLengthMs)
        assertTrue(alarm.isAllowWhileIdle)
    }

    /** 리뷰 C. 거부 상태에서 건 부정확 알람이, 허용 뒤 다시 걸면 같은 시각의 정확한 알람 하나가 된다 */
    @Test
    fun exactAllowedLater_refreshMakesExact() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        scheduler.schedule(endsAt)

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        scheduler.refresh()

        val alarm = alarms.scheduledAlarms.single()
        assertEquals(endsAt.toEpochMilli(), alarm.triggerAtMs)
        assertEquals(ShadowAlarmManager.WINDOW_EXACT, alarm.windowLengthMs)
    }

    /** 리뷰 F. 예약 → 게시 → 존재 확인 → 취소 순서라, 취소 분기가 알림을 지우는지 따로 본다 */
    @Test
    fun cancel_removesAlarmAndNotification() {
        val notifications = context.getSystemService(NotificationManager::class.java)
        scheduler.schedule(endsAt)
        notifications.createNotificationChannel(
            NotificationChannel(RestEndNotifier.CHANNEL_ID, "휴식 알림", NotificationManager.IMPORTANCE_HIGH),
        )
        notifications.notify(
            RestEndNotifier.NOTIFICATION_ID,
            Notification.Builder(context, RestEndNotifier.CHANNEL_ID).setSmallIcon(android.R.drawable.ic_dialog_info).build(),
        )
        assertEquals(1, shadowOf(notifications).size())

        scheduler.schedule(null)

        assertTrue(alarms.scheduledAlarms.isEmpty())
        assertEquals(0, shadowOf(notifications).size())
    }
}
