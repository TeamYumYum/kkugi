package com.nyamnyam.feature.workout.data.rest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [AlarmManagerRestScheduler]의 알람을 받는다. 프로세스가 죽어 있었어도 시스템이 깨운다(플랜 결정 9). 대조와 알림은 [RestEndNotifier]가 한다 */
@AndroidEntryPoint
class RestEndReceiver : BroadcastReceiver() {
    @Inject lateinit var notifier: RestEndNotifier

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val endsAt = intent.getLongExtra(EXTRA_ENDS_AT, 0)
        // Room 조회를 기다리는 동안 수신기가 끝나지 않게 한다
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                notifier.onAlarm(endsAt)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_ENDS_AT = "endsAtEpochMillis"
    }
}
