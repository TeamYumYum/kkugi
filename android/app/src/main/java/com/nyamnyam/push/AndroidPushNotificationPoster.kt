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

/**
 * "꾸기 알림" 채널 하나에 게시한다(플랜 S15P31E101-363 U7, 기본 중요도). 알림 키를 tag로 써서 같은 키의 알림은 하나로 덮어쓴다.
 * 알림 권한이 없거나 알림을 꺼 두었으면 게시하지 않는다(Q-MEMBER-16). 누르면 앱을 연다.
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
                    val spec = notificationLaunchSpec(key, destination)
                    spec.dataUri?.let { uri -> it.data = Uri.parse(uri) }
                    it.addFlags(spec.activityFlags)
                    spec.destination?.let { target -> it.putExtra(HomeWidgetDestination.EXTRA, target) }
                    PendingIntent.getActivity(context, spec.requestCode, it, spec.pendingIntentFlags)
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
