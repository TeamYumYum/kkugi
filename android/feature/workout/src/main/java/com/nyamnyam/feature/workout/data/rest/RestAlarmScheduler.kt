package com.nyamnyam.feature.workout.data.rest

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Instant
import javax.inject.Inject

/** 휴식 끝 알람(S15P31E101-327). 운동 화면이 휴식을 저장한 뒤 부른다. ViewModel 테스트는 가짜 구현을 쓴다 */
interface RestAlarmScheduler {
    /** [endsAt]에 알람을 하나 예약해 이전 예약을 덮는다. null이면 예약과 떠 있는 휴식 알림을 지운다 */
    fun schedule(endsAt: Instant?)

    /** 지금 예약을 다시 건다. 정확한 알람 권한이 바뀐 뒤 부른다(리뷰 C) */
    fun refresh()
}

/**
 * 앱 전체에 하나인 `AlarmManager` 예약이다(플랜 결정 1·2·7). 정확한 알람이 허용됐을 때만 정확히 울리고, 거부됐으면 부정확 알람으로
 * 예약해 늦을 수 있다. 어느 쪽이든 화면이 꺼진 대기 상태에서도 울린다. 예약 변경은 [RestAlertState]의 잠금 안에서 하므로
 * 울릴 때의 게시와 엇갈리지 않는다. 울릴 때 대조는 [RestEndNotifier]가 한다.
 */
class AlarmManagerRestScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : RestAlarmScheduler {
        private val alarms get() = context.getSystemService(AlarmManager::class.java)

        override fun schedule(endsAt: Instant?) =
            RestAlertState.schedule(endsAt?.toEpochMilli()) { at ->
                // 새 휴식을 시작하거나 휴식이 사라지면 지난 휴식의 알림은 의미가 없다
                context.getSystemService(NotificationManager::class.java).cancel(RestEndNotifier.NOTIFICATION_ID)
                if (at == null) alarms.cancel(alarmIntent(0)) else set(at)
            }

        // 이미 지난 휴식은 다시 걸지 않는다. 지난 시각의 알람은 바로 울리기 때문이다
        override fun refresh() = RestAlertState.rearm { at -> if (at > System.currentTimeMillis()) set(at) }

        private fun set(at: Long) {
            val pending = alarmIntent(at)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }

        // 요청 코드와 대상이 같아 하나로 취급된다. 종료 시각은 extra라 매번 새 값으로 덮는다
        private fun alarmIntent(endsAtMillis: Long): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, RestEndReceiver::class.java).putExtra(RestEndReceiver.EXTRA_ENDS_AT, endsAtMillis),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
