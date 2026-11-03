package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.workout.TodayWorkout
import org.junit.Assert.assertEquals
import org.junit.Test

/** 운동 칸을 눌렀을 때의 목적지(플랜 S15P31E101-449 T13). 위젯은 운동을 시작하지 않는다 */
class HomeWidgetDestinationTest {
    @Test
    fun workoutCellDestination() {
        assertEquals("workout-session", HomeWidgetDestination.forWorkout(TodayWorkout.InProgress("가슴", 1, 3)))
        assertEquals("workout", HomeWidgetDestination.forWorkout(TodayWorkout.Planned("가슴")))
        assertEquals("workout", HomeWidgetDestination.forWorkout(TodayWorkout.Done("가슴")))
        assertEquals("workout", HomeWidgetDestination.forWorkout(TodayWorkout.None))
        assertEquals("workout", HomeWidgetDestination.forWorkout(null))
    }
}
