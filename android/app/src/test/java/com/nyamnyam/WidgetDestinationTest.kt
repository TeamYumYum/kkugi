package com.nyamnyam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 위젯 목적지 이름을 경로로 바꾼다(플랜 S15P31E101-448 T12) */
class WidgetDestinationTest {
    @Test
    fun mapsKnownDestinations() {
        assertEquals("home", WidgetDestination.routeOf("home"))
        assertEquals("meal-photo", WidgetDestination.routeOf("meal-photo"))
    }

    @Test
    fun ignoresUnknownOrMissing() {
        assertNull(WidgetDestination.routeOf("workout-home"))
        assertNull(WidgetDestination.routeOf(""))
        assertNull(WidgetDestination.routeOf(null))
    }

    @Test
    fun homeWidgetKeepsDraftScreen() {
        assertTrue(WidgetDestination.keepsCurrentScreen("home", "meal-photo"))
        assertFalse(WidgetDestination.keepsCurrentScreen("home", "workout-home"))
        assertFalse(WidgetDestination.keepsCurrentScreen("meal-photo", "meal-photo"))
    }

    @Test
    fun restoresOnlyUnconsumedDestination() {
        assertEquals("meal-photo", WidgetDestination.initialValue("meal-photo", true, false, "home"))
        assertNull(WidgetDestination.initialValue(null, true, false, "meal-photo"))
        assertNull(WidgetDestination.initialValue(null, false, true, "meal-photo"))
        assertEquals("home", WidgetDestination.initialValue(null, false, false, "home"))
    }
}
