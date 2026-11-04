package com.nyamnyam.push

import android.app.PendingIntent
import android.content.Intent
import com.nyamnyam.core.push.PushDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationLaunchSpecTest {
    @Test
    fun ordinaryNotificationPreservesLauncherIntentAndPendingIntentOptions() {
        val spec = notificationLaunchSpec("MEAL_REMINDER:2026-11-03", null)
        assertNull(spec.dataUri)
        assertNull(spec.destination)
        assertEquals(0, spec.activityFlags)
        assertEquals(0, spec.requestCode)
        assertEquals(PendingIntent.FLAG_IMMUTABLE, spec.pendingIntentFlags)
    }

    @Test
    fun onlyLastMealAddsDestinationAndActivityFlagsWithStableKeyIdentity() {
        val key = "LAST_MEAL:2026-11-03/a b"
        val spec = notificationLaunchSpec(key, PushDestination.HOME)
        assertEquals("kkugi://notification/LAST_MEAL%3A2026-11-03%2Fa%20b", spec.dataUri)
        assertEquals(PushDestination.HOME.value, spec.destination)
        assertEquals(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP, spec.activityFlags)
        assertEquals(0, spec.requestCode)
        assertEquals(PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT, spec.pendingIntentFlags)
        assertEquals(spec, notificationLaunchSpec(key, PushDestination.HOME))
    }
}
