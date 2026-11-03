package com.nyamnyam.feature.home.ui.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 폰 홈 화면에 놓인 꾸기 위젯을 다시 그리게 한다(ADR-0032 결정 4). 앱이 화면에서 사라질 때와 로그아웃·탈퇴 정리 때 부른다.
 * 위젯이 놓여 있지 않으면 아무 일도 하지 않는다.
 */
interface HomeWidgetUpdater {
    /** 갱신을 요청하고 바로 돌아온다. 실패는 다음 갱신에 맡기고 무시한다 */
    fun requestUpdate()

    /** 상태를 다시 읽고 위젯을 다시 그릴 때까지 기다린다. 자정 수신기가 쓴다(S15P31E101-456 D7). 실패하면 예외를 던진다 */
    suspend fun updateNow()

    /** 로그아웃 정리 직후에는 이전 로그인 세션을 다시 읽지 않고 안내를 그린다. */
    suspend fun clearAndUpdate()

    /** 새 로그인이 끝나면 표시 상태를 다시 읽을 수 있게 한다. */
    suspend fun resumeAfterSignIn()
}

/**
 * [HomeWidgetUpdater] 구현. 화면 생명주기와 무관하게 끝나도록 앱 전체 범위의 코루틴에서 Glance 갱신을 부른다.
 * `MainActivity.onStop`에서 불려도 화면이 사라지며 취소되지 않게 하기 위해서다.
 */
class GlanceHomeWidgetUpdater
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val displayState: HomeWidgetDisplayState,
    ) : HomeWidgetUpdater {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        override fun requestUpdate() {
            scope.launch {
                try {
                    updateNow()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // 갱신 실패는 30분 주기 갱신이나 다음 요청이 다시 그린다
                }
            }
        }

        override suspend fun updateNow() {
            displayState.refresh()
            KkugiHomeWidget().updateAll(context)
        }

        override suspend fun clearAndUpdate() {
            displayState.clear()
            requestUpdate()
        }

        override suspend fun resumeAfterSignIn() {
            displayState.resumeAfterSignIn()
            requestUpdate()
        }
    }
