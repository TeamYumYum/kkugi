package com.nyamnyam.push

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nyamnyam.R
import com.nyamnyam.core.push.PushDestination
import com.nyamnyam.core.push.PushNotificationPoster
import com.nyamnyam.designsystem.icon.KkugiIcons
import com.nyamnyam.feature.home.ui.widget.HomeWidgetDestination
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import com.nyamnyam.PushDestination as WeeklyReportPush

/**
 * "꾸기 알림" 채널 하나에 게시한다(플랜 S15P31E101-363 U7, 기본 중요도). 알림 키를 tag로 써서 같은 키의 알림은 하나로 덮어쓴다.
 * 알림 권한이 없거나 알림을 꺼 두었으면 게시하지 않는다(Q-MEMBER-16). 누르면 앱을 연다. 주간 리포트 알림은 그 주 리포트를 연다(S15P31E101-461).
 */
class AndroidPushNotificationPoster
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : PushNotificationPoster {
        override fun post(
            key: String,
            title: String,
            body: String,
            destination: PushDestination?,
            extras: Map<String, String>,
        ) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (!manager.areNotificationsEnabled()) return
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.push_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
            )
            val open =
                context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
                    val weeklyReport = it.weeklyReportOrNull(key, extras)
                    if (weeklyReport != null) {
                        // 주간 리포트 알림은 주마다 열 화면이 달라 requestCode를 키마다 달리하고 extra를 새로 싣는다(S15P31E101-461 D10)
                        PendingIntent.getActivity(
                            context,
                            key.hashCode(),
                            weeklyReport,
                            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                        )
                    } else {
                        val spec = notificationLaunchSpec(key, destination)
                        spec.dataUri?.let { uri -> it.data = Uri.parse(uri) }
                        it.addFlags(spec.activityFlags)
                        spec.destination?.let { target -> it.putExtra(HomeWidgetDestination.EXTRA, target) }
                        PendingIntent.getActivity(context, spec.requestCode, it, spec.pendingIntentFlags)
                    }
                }
            val notification =
                Notification
                    .Builder(context, CHANNEL_ID)
                    .setSmallIcon(KkugiIcons.bell)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setContentIntent(open)
                    .setAutoCancel(true)
                    .build()
            manager.notify(key, NOTIFICATION_ID, notification)
        }

        /**
         * 주간 리포트 알림이면 그 주 리포트를 열도록 목적지를 실은 Intent를 돌려준다. 앱이 떠 있으면 같은 화면이 Intent를 받게 위젯과 같은 플래그를
         * 쓴다. 주간 리포트 알림이 아니면 null이고, 그때는 기존 구성([notificationLaunchSpec])을 쓴다
         */
        private fun Intent.weeklyReportOrNull(
            key: String,
            extras: Map<String, String>,
        ): Intent? {
            val week = extras[WeeklyReportPush.EXTRA_WEEK_START_DATE]
            if (!key.startsWith(WeeklyReportPush.WEEKLY_REPORT_KEY_PREFIX) || week == null) return null
            return apply {
                setPackage(context.packageName)
                data = Uri.parse("kkugi-push://weekly-report/$week")
                putExtra(WeeklyReportPush.EXTRA_DESTINATION, WeeklyReportPush.WEEKLY_REPORT)
                putExtra(WeeklyReportPush.EXTRA_WEEK_START_DATE, week)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        }

        companion object {
            const val CHANNEL_ID = "kkugi_notification"

            /** tag가 알림을 가르므로 ID는 하나만 쓴다 */
            const val NOTIFICATION_ID = 1
        }
    }

/** 마지막 끼니 외의 알림은 런처 Intent와 기존 PendingIntent 구성을 그대로 쓴다. */
internal fun notificationLaunchSpec(
    key: String,
    destination: PushDestination?,
): NotificationLaunchSpec =
    if (destination == PushDestination.HOME) {
        NotificationLaunchSpec(
            dataUri = "kkugi://notification/" + URLEncoder.encode(key, StandardCharsets.UTF_8.name()).replace("+", "%20"),
            activityFlags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            destination = destination.value,
            pendingIntentFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    } else {
        NotificationLaunchSpec()
    }

internal data class NotificationLaunchSpec(
    val dataUri: String? = null,
    val activityFlags: Int = 0,
    val destination: String? = null,
    val requestCode: Int = 0,
    val pendingIntentFlags: Int = PendingIntent.FLAG_IMMUTABLE,
)
