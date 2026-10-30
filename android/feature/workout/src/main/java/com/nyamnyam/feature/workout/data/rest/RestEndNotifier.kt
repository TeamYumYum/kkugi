package com.nyamnyam.feature.workout.data.rest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.WorkoutSessionRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/**
 * 알람이 울렸을 때 휴식 끝 알림을 한 번 보낸다(REQ-WORKOUT-14, 플랜 결정 3·4·8·10).
 * 현재 회원의 진행 중 휴식 종료 시각이 알람 시각과 같을 때만 보내므로, 로그아웃(세션이 보이지 않음)·종료·폐기·건너뛰기·연장 뒤의 이전 알람은 울리지 않는다.
 * 게시 직전에 [RestAlertState]의 잠금 안에서 예약·화면 표시·이미 알림을 다시 확인한다(리뷰 B·E). 화면이 보여 생략한 알림은 화면이 그 휴식을 알리기 전에 사라지면 그때 게시된다(S15P31E101-398 리뷰 A). 알림이나 "휴식 알림" 채널이 꺼져 있으면 아무것도 하지 않는다(리뷰 D).
 */
class RestEndNotifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val sessionRepository: WorkoutSessionRepository,
    ) {
        suspend fun onAlarm(endsAtMillis: Long) {
            val rest = sessionRepository.getActiveSession()?.rest ?: return
            if (rest.endsAt.toEpochMilli() != endsAtMillis) return
            val manager = context.getSystemService(NotificationManager::class.java)
            if (!manager.areNotificationsEnabled()) return
            if (manager.getNotificationChannel(CHANNEL_ID)?.importance == NotificationManager.IMPORTANCE_NONE) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.rest_alert_channel_name),
                    NotificationManager.IMPORTANCE_HIGH,
                ).apply {
                    description = context.getString(R.string.rest_alert_channel_description)
                    // 진동만 한다(Q4). 소리는 사용자가 채널 설정에서 켤 수 있다
                    enableVibration(true)
                    setSound(null, null)
                },
            )
            val open =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    PendingIntent.getActivity(context, 0, it, PendingIntent.FLAG_IMMUTABLE)
                }
            val notification =
                Notification
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(KkugiIcons.bell)
                    .setContentTitle(context.getString(R.string.rest_alert_title))
                    .setContentText(context.getString(R.string.rest_alert_text))
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            RestAlertState.claimForNotification(endsAtMillis) { manager.notify(NOTIFICATION_ID, notification) }
        }

        companion object {
            const val CHANNEL_ID = "workout_rest_end"
            const val NOTIFICATION_ID = 327
        }
    }
