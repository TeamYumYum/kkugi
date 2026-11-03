package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GStreakMilestoneTest {
    private val badge = GrowthBadge("DIET_CUSTOM", "서버의 다음 뱃지", "조건", "DIET", "STREAK_DAYS", 19, null)

    @Test
    fun serverThreshold() {
        val summary = GrowthSamples.ongoing.copy(badges = listOf(badge))
        val next = summary.toDetailContent().nextDietBadge!!
        assertEquals(badge.name, next.name)
        assertEquals((19 - summary.dietStreak.days).coerceAtLeast(0), next.remainingDays)
    }

    @Test
    fun unsupported() {
        assertNull(
            GrowthSamples.ongoing.copy(badges = listOf(badge.copy(category = "WORKOUT"), badge.copy(threshold = 0))).nextDietMilestone(),
        )
    }

    @Test
    fun earned() {
        val summary = GrowthSamples.ongoing
        assertNull(summary.copy(badges = listOf(badge.copy(earnedOn = summary.today))).nextDietMilestone())
        assertEquals(19, summary.copy(started = false, badges = listOf(badge)).nextDietMilestone()!!.remainingDays)
    }
}
