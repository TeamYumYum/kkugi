package com.nyamnyam.feature.workout.ui.workoutsession

import android.app.NotificationManager
import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.feature.workout.data.FakeWorkoutSessionRepository
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.rest.AlarmManagerRestScheduler
import com.nyamnyam.feature.workout.data.rest.RestAlertState
import com.nyamnyam.feature.workout.data.rest.RestEndNotifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Instant

/**
 * 플랜 S15P31E101-398 T1-T7. 화면 카운트다운은 RESUMED인 동안만 휴식을 차지하므로, 화면이 멈춘 사이 끝난 휴식은 알람이 알림으로 알린다.
 * 가상 시간을 지금 시각으로 쓰고, 화면의 `LifecycleResumeEffect`가 하던 대로 RESUMED일 때만 `sessionScreenVisible`을 켠다
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RestCountdownTest {
    private val dispatcher = StandardTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications = shadowOf(context.getSystemService(NotificationManager::class.java))
    private val endsAt = Instant.ofEpochMilli(REST_MILLIS)
    private val rest = SessionRest(endsAt, 1, 1)
    private val notifier = RestEndNotifier(context, FakeWorkoutSessionRepository(active = session()))

    /** 화면 경로가 휴식이 끝났다고 본 횟수와 그때마다 햅틱을 차지했는지 */
    private val hapticClaims = mutableListOf<Boolean>()
    private var ticks = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        RestAlertState.reset()
        AlarmManagerRestScheduler(context).schedule(endsAt)
    }

    @After
    fun tearDown() {
        RestAlertState.reset()
        Dispatchers.resetMain()
    }

    @Test
    fun stoppedScreen_restEnds_notificationPosts() =
        runTest(dispatcher) {
            val screen = screen()
            advanceTimeBy(10_000)
            screen.move(Lifecycle.State.CREATED)

            advanceTimeBy(REST_MILLIS)
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(emptyList<Boolean>(), hapticClaims)
            assertEquals(1, notifications.size())
        }

    @Test
    fun visibleScreen_restEnds_hapticOnly() =
        runTest(dispatcher) {
            screen()

            advanceTimeBy(REST_MILLIS + 1)
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(listOf(true), hapticClaims)
            assertEquals(0, notifications.size())
        }

    /** -327 리뷰 E 회귀. 회전 사이(PAUSED)에 알람이 알리면 새 화면은 끝난 휴식을 보되 햅틱을 주지 않는다 */
    @Test
    fun rotation_noDoubleAlert() =
        runTest(dispatcher) {
            val old = screen()
            advanceTimeBy(REST_MILLIS - 500)
            old.move(Lifecycle.State.STARTED)

            advanceTimeBy(1_000)
            notifier.onAlarm(endsAt.toEpochMilli())
            old.move(Lifecycle.State.DESTROYED)
            screen()

            assertEquals(1, notifications.size())
            assertEquals(listOf(false), hapticClaims)
        }

    /** 정확한 알람이 없어 알람이 30초 늦게 와도, 화면이 멈춰 있었으면 게시한다(-327 결정 2) */
    @Test
    fun lateAlarmWithoutExact_posts() =
        runTest(dispatcher) {
            val screen = screen()
            advanceTimeBy(10_000)
            screen.move(Lifecycle.State.CREATED)

            advanceTimeBy(REST_MILLIS + 30_000)
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(1, notifications.size())
            assertEquals(emptyList<Boolean>(), hapticClaims)
        }

    /** 알림이 이미 왔으면 돌아왔을 때 지난 휴식으로 끝내되 햅틱은 없고, 카운트다운은 더 돌지 않는다 */
    @Test
    fun resumeAfterRestEnded_finishesWithoutHapticWhenNotified() =
        runTest(dispatcher) {
            val screen = screen()
            advanceTimeBy(10_000)
            screen.move(Lifecycle.State.CREATED)
            advanceTimeBy(REST_MILLIS)
            notifier.onAlarm(endsAt.toEpochMilli())

            screen.move(Lifecycle.State.RESUMED)
            val ticksAtResume = ticks
            advanceTimeBy(5_000)

            assertEquals(listOf(false), hapticClaims)
            assertEquals(ticksAtResume, ticks)
            assertEquals(1, notifications.size())
        }

    /** 알람이 아직 오지 않았을 때 돌아오면 햅틱 한 번으로 알리고, 늦게 온 알람은 게시하지 않는다 */
    @Test
    fun resumeBeforeLateAlarm_hapticThenAlarmSkipped() =
        runTest(dispatcher) {
            val screen = screen()
            advanceTimeBy(10_000)
            screen.move(Lifecycle.State.CREATED)
            advanceTimeBy(REST_MILLIS)

            screen.move(Lifecycle.State.RESUMED)
            notifier.onAlarm(endsAt.toEpochMilli())

            assertEquals(listOf(true), hapticClaims)
            assertEquals(0, notifications.size())
        }

    /**
     * 리뷰 A. 종료 60.5초에 화면이 보이는 채 알람이 와 알림을 생략하고, 화면이 다음 초 경계(61초)에 닿기 전 60.6초에 멈추면
     * 생략한 알림을 그때 게시한다. 다시 돌아오면 지난 휴식으로 끝내되 햅틱은 없다
     */
    @Test
    fun alarmWhileVisibleThenPause_posts() =
        runTest(dispatcher) {
            val endsAt = Instant.ofEpochMilli(60_500)
            val rest = SessionRest(endsAt, 1, 1)
            val notifier = RestEndNotifier(context, FakeWorkoutSessionRepository(active = session(rest)))
            AlarmManagerRestScheduler(context).schedule(endsAt)
            val screen = screen(rest)
            advanceTimeBy(60_500)

            notifier.onAlarm(endsAt.toEpochMilli())
            assertEquals(0, notifications.size())
            advanceTimeBy(100)
            screen.move(Lifecycle.State.STARTED)

            assertEquals(1, notifications.size())
            assertEquals(emptyList<Boolean>(), hapticClaims)
            screen.move(Lifecycle.State.RESUMED)
            assertEquals(listOf(false), hapticClaims)
            assertEquals(1, notifications.size())
        }

    /** RESUMED 화면 하나를 띄우고 Route와 같은 콜백으로 카운트다운을 돌린다 */
    private fun TestScope.screen(rest: SessionRest = this@RestCountdownTest.rest): Screen {
        val screen = Screen(this)
        screen.move(Lifecycle.State.RESUMED)
        backgroundScope.launch {
            runRestCountdown(screen.lifecycle, rest, { Instant.ofEpochMilli(testScheduler.currentTime) }, { ticks++ }) {
                hapticClaims += RestAlertState.claimForScreen(rest.endsAt.toEpochMilli())
            }
        }
        runCurrent()
        return screen
    }

    private class Screen(
        private val scope: TestScope,
    ) : LifecycleOwner {
        private val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry

        fun move(state: Lifecycle.State) {
            // 화면은 RESUMED일 때 켜고 PAUSED일 때 끈다(WorkoutSessionRoute의 LifecycleResumeEffect)
            if (state != Lifecycle.State.RESUMED) RestAlertState.sessionScreenVisible = false
            registry.currentState = state
            if (state == Lifecycle.State.RESUMED) RestAlertState.sessionScreenVisible = true
            scope.runCurrent()
        }
    }

    private fun session(rest: SessionRest = this.rest) =
        WorkoutSession(
            clientId = "active",
            startedAt = Instant.EPOCH,
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
            rest = rest,
        )

    private companion object {
        const val REST_MILLIS = 60_000L
    }
}
