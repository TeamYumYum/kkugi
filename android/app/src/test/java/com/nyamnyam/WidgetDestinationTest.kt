package com.nyamnyam

import com.nyamnyam.feature.workout.ui.workoutsession.WorkoutSessionNavigation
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

    /** T11: 운동 칸 목적지(플랜 S15P31E101-449 D8). 진행 중 운동은 운동 탭 위에 연다 */
    @Test
    fun mapsWorkoutDestinations() {
        assertEquals("workout-home", WidgetDestination.routeOf("workout"))
        assertEquals(WorkoutSessionNavigation.RESUME_ROUTE, WidgetDestination.routeOf("workout-session"))
        assertEquals(emptyList<String>(), WidgetDestination.stackOf("home"))
        assertEquals(listOf("meal-photo"), WidgetDestination.stackOf("meal-photo"))
        assertEquals(listOf("workout-home"), WidgetDestination.stackOf("workout-home"))
        assertEquals(
            listOf("workout-home", WorkoutSessionNavigation.RESUME_ROUTE),
            WidgetDestination.stackOf(WorkoutSessionNavigation.RESUME_ROUTE),
        )
    }

    /** T12: 운동 칸은 작성 중일 수 있는 하위 화면과 같은 화면을 유지하고, 탭 루트에서만 이동한다(리뷰 F1) */
    @Test
    fun workoutKeepsSameScreen() {
        assertTrue(WidgetDestination.keepsCurrentScreen(WorkoutSessionNavigation.RESUME_ROUTE, WorkoutSessionNavigation.ROUTE))
        assertFalse(WidgetDestination.keepsCurrentScreen(WorkoutSessionNavigation.RESUME_ROUTE, "workout-home"))
        assertFalse(WidgetDestination.keepsCurrentScreen(WorkoutSessionNavigation.RESUME_ROUTE, "home"))
        assertTrue(WidgetDestination.keepsCurrentScreen("workout-home", "workout-home"))
        assertFalse(WidgetDestination.keepsCurrentScreen("workout-home", "meal-home"))
        assertTrue(WidgetDestination.keepsCurrentScreen("workout-home", "meal-photo"))
        assertTrue(WidgetDestination.keepsCurrentScreen(WorkoutSessionNavigation.RESUME_ROUTE, "meal-photo"))
        assertFalse(WidgetDestination.keepsCurrentScreen("workout-home", null))
    }

    @Test
    fun restoresOnlyUnconsumedDestination() {
        assertEquals("meal-photo", WidgetDestination.initialValue("meal-photo", true, false, "home"))
        assertNull(WidgetDestination.initialValue(null, true, false, "meal-photo"))
        assertNull(WidgetDestination.initialValue(null, false, true, "meal-photo"))
        assertEquals("home", WidgetDestination.initialValue(null, false, false, "home"))
    }
}
