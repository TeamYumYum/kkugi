package com.nyamnyam.feature.home.ui.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import javax.inject.Inject

/**
 * 한국 자정 뒤 위젯을 다시 그리게 하는 알람(플랜 S15P31E101-456 D2·D3). 위젯을 그릴 때와 알람·시각 변경을 받을 때 다시 건다.
 * 같은 알람을 덮어쓰므로 알람은 늘 하나다. 마지막 위젯이 빠지면 취소한다.
 */
interface HomeWidgetMidnightScheduler {
    /** 다음 자정 알람을 건다. 이미 걸려 있으면 새 시각으로 바꾼다 */
    fun schedule()

    fun cancel()
}

/**
 * [AlarmManager]로 거는 구현. 기기를 깨우지 않는 `RTC` 창 알람이다. 화면이 꺼져 있으면 위젯을 보는 사람이 없고,
 * 화면을 켜면 밀린 알람이 울린다. 정확한 알람은 쓰지 않는다(Q3). 권한이 필요 없고 Workout의 정확한 알람 권한에 기대지 않기 위해서다.
 *
 * @param clock 지금 시각. 테스트가 고정한다
 */
class AlarmManagerHomeWidgetMidnightScheduler internal constructor(
    private val context: Context,
    private val clock: Clock,
) : HomeWidgetMidnightScheduler {
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) : this(context, Clock.systemUTC())

    override fun schedule() {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val at = HomeWidgetMidnight.nextTrigger(clock.instant())
        alarms.setWindow(AlarmManager.RTC, at.toEpochMilli(), HomeWidgetMidnight.WINDOW.toMillis(), pendingIntent())
    }

    override fun cancel() {
        context.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent())
    }

    /** 요청 코드와 동작이 고정이라 매번 같은 알람을 가리킨다. 외부에 열지 않은 수신기를 명시적으로 부른다 */
    private fun pendingIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, HomeWidgetMidnightReceiver::class.java).setAction(HomeWidgetMidnightHandler.ACTION_MIDNIGHT),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private companion object {
        const val REQUEST_CODE = 4560
    }
}
