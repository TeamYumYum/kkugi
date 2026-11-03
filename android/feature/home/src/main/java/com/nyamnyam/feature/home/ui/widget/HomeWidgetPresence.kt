package com.nyamnyam.feature.home.ui.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

/** 홈 화면에 꾸기 위젯이 하나 이상 놓여 있는지(S15P31E101-456 리뷰 U1). 자정 알람은 위젯이 있을 때만 둔다 */
fun interface HomeWidgetPresence {
    fun hasWidget(): Boolean
}

/** 런처에 놓인 위젯 ID를 [AppWidgetManager]로 센다 */
class AppWidgetManagerHomeWidgetPresence
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) : HomeWidgetPresence {
        override fun hasWidget(): Boolean {
            val manager = AppWidgetManager.getInstance(context) ?: return false
            return manager.getAppWidgetIds(ComponentName(context, KkugiHomeWidgetReceiver::class.java)).isNotEmpty()
        }
    }
