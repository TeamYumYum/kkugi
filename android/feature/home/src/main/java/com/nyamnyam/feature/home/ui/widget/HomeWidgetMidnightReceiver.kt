package com.nyamnyam.feature.home.ui.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject

/**
 * 자정 알람과 시각 변경을 받아 다음 알람을 다시 걸고 위젯을 다시 그린다(플랜 S15P31E101-456 D4·D5·D7).
 * 알람을 먼저 건다. 갱신이 실패하거나 늦어도 다음 날 알람은 남아야 하기 때문이다. 갱신 실패는 30분 주기 갱신에 맡긴다.
 * 위젯이 놓여 있지 않으면 알람을 취소하고 끝낸다. 시각 변경 방송은 위젯이 없는 기기에도 오기 때문이다(리뷰 U1).
 */
class HomeWidgetMidnightHandler
    @Inject
    constructor(
        private val scheduler: HomeWidgetMidnightScheduler,
        private val updater: HomeWidgetUpdater,
        private val presence: HomeWidgetPresence,
    ) {
        /** 다루는 동작이면 처리하고 true다. 그 밖의 동작은 아무것도 하지 않는다 */
        suspend fun handle(action: String?): Boolean {
            if (action !in ACTIONS) return false
            if (!presence.hasWidget()) {
                scheduler.cancel()
                return true
            }
            scheduler.schedule()
            try {
                updater.updateNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 다음 30분 주기 갱신이 다시 그린다
            }
            return true
        }

        companion object {
            /** 자정 알람. 이 앱만 보내므로 패키지 이름을 붙인다 */
            const val ACTION_MIDNIGHT = "com.nyamnyam.widget.MIDNIGHT"

            /**
             * 회원이 시계나 시간대를 바꾸면 알람 시각이 어긋나므로 다시 건다. 두 방송은 매니페스트 수신기에 오는 예외 목록에 있다.
             * `DATE_CHANGED`는 그 목록에 없어 받지 않는다(D4)
             */
            val ACTIONS: Set<String> = setOf(ACTION_MIDNIGHT, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)
        }
    }

/**
 * [HomeWidgetMidnightHandler]를 부르는 수신기. 외부에 열지 않는다(매니페스트 `exported=false`). 시스템 방송과 이 앱의 알람만 받는다.
 * 수신이 바로 끝나면 프로세스가 갱신 전에 정리될 수 있어 `goAsync`로 최대 10초 기다린다(D5).
 */
class HomeWidgetMidnightReceiver : BroadcastReceiver() {
    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val action = intent.action
        if (action !in HomeWidgetMidnightHandler.ACTIONS) return
        val handler =
            EntryPointAccessors.fromApplication(context.applicationContext, HomeWidgetEntryPoint::class.java).homeWidgetMidnightHandler()
        val pending = goAsync()
        scope.launch {
            try {
                withTimeoutOrNull(RECEIVE_TIMEOUT_MS) { handler.handle(action) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        /** 수신 처리는 10초 안에 끝내야 한다. 넘기면 다음 주기 갱신에 맡긴다 */
        const val RECEIVE_TIMEOUT_MS = 10_000L

        /** 수신기는 짧게 살므로 앱 전체 범위의 코루틴에서 처리한다. [GlanceHomeWidgetUpdater]와 같은 방식이다 */
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}
