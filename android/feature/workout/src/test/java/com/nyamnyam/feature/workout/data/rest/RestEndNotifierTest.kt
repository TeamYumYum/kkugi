package com.nyamnyam.feature.workout.data.rest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Instant

/**
 * 플랜 S15P31E101-327 T13-T16, 리뷰 B·D·E 추가 테스트. 진행 중 휴식과 알람 시각이 같고, 게시 직전에도 예약이 그대로이며
 * 운동 화면이 보이지 않을 때만 알림 하나를 보낸다. 한 휴식은 알림과 화면 햅틱 중 한 경로로만 알린다
 */
@RunWith(RobolectricTestRunner::class)
class RestEndNotifierTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val notifications = shadowOf(manager)
    private val endsAt = Instant.parse("2026-10-29T10:02:00Z")
    private val sessions = FakeWorkoutSessionRepository(active = session(SessionRest(endsAt, 1, 1)))
    private val notifier = RestEndNotifier(context, sessions)
    private val scheduler = AlarmManagerRestScheduler(context)

    @Before
    fun setUp() = RestAlertState.reset()

    @After
    fun tearDown() = RestAlertState.reset()

    @Test
    fun matchingRest_postsOneNotification() =
        runTest {
            scheduler.schedule(endsAt)

            notifier.onAlarm(endsAt.toEpochMilli())
            notifier.onAlarm(endsAt.toEpochMilli())

            val posted = notifications.getNotification(RestEndNotifier.NOTIFICATION_ID)
            assertEquals(1, notifications.size())
            assertEquals(RestEndNotifier.CHANNEL_ID, posted.channelId)
            assertEquals("휴식이 끝났어요", posted.extras.getString(Notification.EXTRA_TITLE))
            assertEquals("다음 세트를 시작하세요.", posted.extras.getString(Notification.EXTRA_TEXT))
            val channel = notifications.notificationChannels.single { it.id == RestEndNotifier.CHANNEL_ID }
            assertEquals(true, channel.shouldVibrate())
            assertEquals(null, channel.sound)
        }

    /** 프로세스가 새로 떠 예약을 모르면 Room 대조만으로 알린다(결정 9) */
    @Test
    fun freshProcess_postsByRoomMatch() =
        runTest {
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(1, notifications.size())
        }

    @Test
    fun sessionScreenVisible_postsNothing() =
        runTest {
            RestAlertState.sessionScreenVisible = true

            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(0, notifications.size())
        }

    @Test
    fun staleOrLoggedOut_postsNothing() =
        runTest {
            // 연장·건너뛰기 뒤 남은 이전 알람
            sessions.active = session(SessionRest(endsAt.plusSeconds(30), 1, 1))
            notifier.onAlarm(endsAt.toEpochMilli())
            sessions.active = session(rest = null)
            notifier.onAlarm(endsAt.toEpochMilli())
            // 로그아웃·종료·폐기로 진행 중 세션이 보이지 않음
            sessions.active = null
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(0, notifications.size())
        }

    @Test
    fun notificationsDenied_postsNothing() =
        runTest {
            notifications.setNotificationsEnabled(false)

            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(0, notifications.size())
        }

    /** 리뷰 D. "휴식 알림" 채널만 꺼져 있으면 게시하지 않고 화면 햅틱 몫도 차지하지 않는다 */
    @Test
    fun channelOff_postsNothing() =
        runTest {
            manager.createNotificationChannel(NotificationChannel(RestEndNotifier.CHANNEL_ID, "휴식 알림", NotificationManager.IMPORTANCE_NONE))

            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(0, notifications.size())
            assertTrue(RestAlertState.claimForScreen(endsAt.toEpochMilli()))
        }

    /** 리뷰 B. Room을 읽은 뒤 게시하기 전에 휴식을 건너뛰면(예약 취소) 게시하지 않는다 */
    @Test
    fun cancelledWhileReading_postsNothing() =
        runTest {
            scheduler.schedule(endsAt)
            val gate = CompletableDeferred<Unit>()
            sessions.activeGate = gate
            val alarm = launch { notifier.onAlarm(endsAt.toEpochMilli()) }
            runCurrent()

            scheduler.schedule(null)
            gate.complete(Unit)
            alarm.join()

            assertEquals(0, notifications.size())
        }

    /** 리뷰 B. Room을 읽는 사이 운동 화면이 돌아오면 게시하지 않는다 */
    @Test
    fun screenResumedWhileReading_postsNothing() =
        runTest {
            scheduler.schedule(endsAt)
            val gate = CompletableDeferred<Unit>()
            sessions.activeGate = gate
            val alarm = launch { notifier.onAlarm(endsAt.toEpochMilli()) }
            runCurrent()

            RestAlertState.sessionScreenVisible = true
            gate.complete(Unit)
            alarm.join()

            assertEquals(0, notifications.size())
        }

    /** 리뷰 E. 회전으로 화면이 잠깐 보이지 않는 사이 알림이 나가면, 새 화면은 같은 휴식에 햅틱을 주지 않는다 */
    @Test
    fun rotation_notificationThenNewScreenSkipsHaptic() =
        runTest {
            scheduler.schedule(endsAt)
            RestAlertState.sessionScreenVisible = false

            notifier.onAlarm(endsAt.toEpochMilli())
            RestAlertState.sessionScreenVisible = true

            assertEquals(1, notifications.size())
            assertFalse(RestAlertState.claimForScreen(endsAt.toEpochMilli()))
        }

    /** 리뷰 E. 화면이 먼저 햅틱으로 알렸으면, 화면이 사라진 뒤 늦게 온 알람은 게시하지 않는다 */
    @Test
    fun hapticFirst_lateAlarmPostsNothing() =
        runTest {
            scheduler.schedule(endsAt)
            assertTrue(RestAlertState.claimForScreen(endsAt.toEpochMilli()))

            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(0, notifications.size())
        }

    private fun session(rest: SessionRest?) =
        WorkoutSession(
            clientId = "active",
            startedAt = endsAt.minusSeconds(600),
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
            rest = rest,
        )
}
