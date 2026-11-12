package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Test

class StreakMarkTest {
    @Test
    fun dietAndWorkoutCombineIntoOneMark() {
        assertEquals(StreakMark.NONE, StreakMark.of(dietAchieved = false, workedOut = false))
        assertEquals(StreakMark.DIET, StreakMark.of(dietAchieved = true, workedOut = false))
        assertEquals(StreakMark.WORKOUT, StreakMark.of(dietAchieved = false, workedOut = true))
        assertEquals(StreakMark.BOTH, StreakMark.of(dietAchieved = true, workedOut = true))
    }
}
