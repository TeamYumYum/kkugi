package com.nyamnyam.feature.workout.ui.workoutsession

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.nyamnyam.designsystem.theme.KkugiTheme
import com.nyamnyam.feature.workout.data.model.SessionRest
import com.nyamnyam.feature.workout.data.model.WorkoutSession
import com.nyamnyam.feature.workout.data.rest.RestEndNotifier
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowAlarmManager
import java.time.Instant

/** 플랜 S15P31E101-327 T17·T18, 리뷰 D. 휴식 중 권한이 없을 때만 휴식 카드 아래에 안내와 버튼을 보인다(시안 1-1·1-2) */
@RunWith(RobolectricTestRunner::class)
class WorkoutSessionScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = Instant.parse("2026-10-29T10:00:00Z")

    @Test
    fun restWithNotificationsOff_showsPermissionCallout() {
        var requests = 0
        show(session(SessionRest(now.plusSeconds(88), 1, 1)), RestAlertPermission.NOTIFICATION_OFF) { requests++ }

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertExists()
        composeRule.onNodeWithText("알림 허용").performClick()
        assertEquals(1, requests)
    }

    /** 리뷰 D. "휴식 알림" 채널만 꺼져 있으면 알림 꺼짐과 같은 안내와 버튼을 보인다 */
    @Test
    fun channelOff_showsNotificationCallout() {
        var requests = 0
        show(session(SessionRest(now.plusSeconds(88), 1, 1)), RestAlertPermission.CHANNEL_OFF) { requests++ }

        composeRule.onNodeWithText(NOTIFICATION_OFF).assertExists()
        composeRule.onNodeWithText("알림 허용").performClick()
        assertEquals(1, requests)
    }

    /** 리뷰 D. 채널 중요도가 NONE이면 권한 판정이 CHANNEL_OFF다. 채널이 아직 없으면 켜진 것으로 본다 */
    @Test
    fun restAlertPermission_detectsChannelOff() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        assertEquals(RestAlertPermission.GRANTED, restAlertPermission(context))

        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(RestEndNotifier.CHANNEL_ID, "휴식 알림", NotificationManager.IMPORTANCE_NONE),
        )

        assertEquals(RestAlertPermission.CHANNEL_OFF, restAlertPermission(context))
    }

    @Test
    fun exactAlarmOff_showsAlarmCallout_noRestHidesCallout() {
        var state by mutableStateOf(session(SessionRest(now.plusSeconds(88), 1, 1)))
        var permission by mutableStateOf(RestAlertPermission.EXACT_ALARM_OFF)
        composeRule.setContent {
            KkugiTheme { screen(state, permission) {} }
        }
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertExists()
        composeRule.onNodeWithText("권한 설정").assertExists()
        composeRule.onNodeWithText(NOTIFICATION_OFF).assertDoesNotExist()

        permission = RestAlertPermission.GRANTED
        composeRule.onNodeWithText(EXACT_ALARM_OFF).assertDoesNotExist()

        permission = RestAlertPermission.NOTIFICATION_OFF
        state = session(rest = null)
        composeRule.onNodeWithText(NOTIFICATION_OFF).assertDoesNotExist()
        composeRule.onNodeWithText("알림 허용").assertDoesNotExist()
    }

    private fun show(
        session: WorkoutSession,
        permission: RestAlertPermission,
        onPermission: () -> Unit,
    ) = composeRule.setContent { KkugiTheme { screen(session, permission, onPermission) } }

    @Composable
    private fun screen(
        session: WorkoutSession,
        permission: RestAlertPermission,
        onPermission: () -> Unit,
    ) = WorkoutSessionScreen(
        uiState = WorkoutSessionUiState(isLoading = false, session = session),
        now = now,
        onBack = {},
        onStep = { _, _ -> },
        onInputChanged = { _, _ -> },
        onEditField = {},
        onCompleteSet = {},
        onSetSelected = {},
        onUncomplete = {},
        onRestExtend = {},
        onRestSkip = {},
        onAddSet = {},
        onAddExercise = {},
        onRetrySave = {},
        restAlert = permission,
        onRestAlertPermission = onPermission,
        editActions = SessionEditActions(),
    )

    private fun session(rest: SessionRest?) =
        WorkoutSession(
            clientId = "active",
            startedAt = now.minusSeconds(600),
            source = null,
            startExercises = emptyList(),
            performedExercises = emptyList(),
            rest = rest,
        )

    private companion object {
        const val NOTIFICATION_OFF = "알림을 허용하면 화면이 꺼져 있어도 휴식이 끝날 때 알려 드려요."
        const val EXACT_ALARM_OFF = "알람 권한을 허용하면 휴식이 끝나는 시각에 맞춰 알려 드려요. 허용하지 않으면 늦게 알릴 수 있어요."
    }
}
