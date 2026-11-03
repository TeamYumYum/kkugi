package com.nyamnyam.feature.home.ui.widget

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * 자정 수신기의 매니페스트 연결(플랜 S15P31E101-456 T18, 리뷰 U2). 수신기가 처리하는 시스템 방송과 매니페스트 필터가 맞고,
 * 수신기는 외부에 열지 않는다. 위젯이 놓여 있지 않으면 위젯이 없다고 본다.
 */
@RunWith(RobolectricTestRunner::class)
class HomeWidgetMidnightWiringTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun manifestRoutesSystemTimeBroadcastsToReceiver() {
        val systemActions = HomeWidgetMidnightHandler.ACTIONS - HomeWidgetMidnightHandler.ACTION_MIDNIGHT
        for (action in systemActions) {
            val receivers = context.packageManager.queryBroadcastReceivers(Intent(action).setPackage(context.packageName), 0)
            val ours = receivers.singleOrNull { it.activityInfo.name == HomeWidgetMidnightReceiver::class.java.name }
            assertTrue("$action 필터가 수신기에 없다", ours != null)
            assertFalse("수신기는 외부에 열지 않는다", ours!!.activityInfo.exported)
        }
    }

    @Test
    fun noPlacedWidgetMeansNoWidget() {
        assertFalse(AppWidgetManagerHomeWidgetPresence(context).hasWidget())
    }
}
