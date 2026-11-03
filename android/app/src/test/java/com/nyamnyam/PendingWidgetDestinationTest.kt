package com.nyamnyam

import com.nyamnyam.core.auth.AuthState
import com.nyamnyam.core.auth.SignOutReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 위젯 목적지는 시작 흐름이 끝난 뒤 한 번만 열고, 로그아웃이면 버린다(플랜 S15P31E101-448 T13, D10) */
class PendingWidgetDestinationTest {
    @Test
    fun notificationKeepsDraftScreensWithoutLeavingAPendingNavigation() {
        for (screen in listOf(
            "meal-entry",
            "last-meal-entry/{foodId}/{foodName}/{grams}/{kcal}/{carbohydrate}/{protein}/{fat}",
            "meal-edit/{mealId}",
            "weight-records",
        )) {
            val pending = PendingWidgetDestination().apply { offer(com.nyamnyam.core.push.PushDestination.HOME.value) }
            assertNull(pending.takeForNavigation(AuthState.SignedIn, screen))
            assertNull(pending.route)
            assertNull(pending.takeForNavigation(AuthState.SignedIn, "meal-home"))
        }
    }

    @Test
    fun notificationOpensHomeFromRegularTab() {
        val pending = PendingWidgetDestination().apply { offer(com.nyamnyam.core.push.PushDestination.HOME.value) }
        assertEquals("home", pending.takeForNavigation(AuthState.SignedIn, "meal-home"))
        assertNull(pending.route)
    }

    @Test
    fun lastMealNotificationOpensHomeOnlyAfterStartAndDiscardsBeforeLoginOrOnboarding() {
        val value = com.nyamnyam.core.push.PushDestination.HOME.value
        val pending = PendingWidgetDestination().apply { offer(value) }
        assertNull(pending.take(AuthState.Unknown, "start"))
        assertEquals(value, pending.savedValue)
        val restored = PendingWidgetDestination().apply { offer(pending.savedValue) }
        assertEquals(true, restored.fromNotification)
        assertEquals("home", restored.take(AuthState.SignedIn, "meal-entry"))
        assertNull(restored.take(AuthState.SignedIn, "home"))
        assertEquals("home", WidgetDestination.routeOf(value))
        assertEquals(emptyList<String>(), WidgetDestination.stackOf("home"))
        for (screen in listOf("login", "onboarding")) {
            val before = PendingWidgetDestination().apply { offer(value) }
            assertNull(before.take(AuthState.SignedIn, screen))
            assertNull(before.route)
            assertNull(before.take(AuthState.SignedIn, "home"))
        }
        val signedOut = PendingWidgetDestination().apply { offer(value) }
        assertNull(signedOut.take(AuthState.SignedOut(SignOutReason.NONE), "start"))
        assertNull(signedOut.take(AuthState.SignedIn, "home"))
    }

    @Test
    fun waitsForStartFlowThenOpensOnce() {
        val pending = PendingWidgetDestination().apply { offer("meal-photo") }

        assertNull(pending.take(AuthState.Unknown, "start"))
        assertNull(pending.take(AuthState.SignedIn, "start"))
        assertNull(pending.take(AuthState.SignedIn, "onboarding"))
        assertNull(pending.take(AuthState.SignedIn, null))
        assertEquals("meal-photo", pending.take(AuthState.SignedIn, "home"))
        assertNull(pending.take(AuthState.SignedIn, "home"))
    }

    @Test
    fun discardsWhenSignedOut() {
        val pending = PendingWidgetDestination().apply { offer("home") }

        assertNull(pending.take(AuthState.SignedOut(SignOutReason.NONE), "login"))
        assertNull(pending.route)
        assertNull(pending.take(AuthState.SignedIn, "home"))
    }

    /** 앱이 떠 있는 동안 다른 탭에 있어도 연다 */
    @Test
    fun opensFromAnotherScreen() {
        val pending = PendingWidgetDestination().apply { offer("home") }

        assertEquals("home", pending.take(AuthState.SignedIn, "workout-home"))
    }

    /** 모르는 목적지는 이전 목적지를 지우지 않는다 */
    @Test
    fun unknownOfferKeepsPrevious() {
        val pending = PendingWidgetDestination().apply { offer("meal-photo") }

        pending.offer("unknown")

        assertEquals("meal-photo", pending.route)
    }
}
