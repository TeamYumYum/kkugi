package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Test

class StreakDetailUiStateTest {
    @Test
    fun `PR과_첫_기록은_스트릭_상세에_섞이지_않는다`() {
        val badges =
            listOf(
                GrowthBadge("D3", "식단 3일", "조건", "DIET", "STREAK_DAYS", 3, null),
                GrowthBadge("W1", "운동 1주", "조건", "WORKOUT", "STREAK_WEEKS", 1, null),
                GrowthBadge("PR1", "첫 PR", "조건", "WORKOUT", "PR_COUNT", 1, null),
                GrowthBadge("FIRST", "첫 운동", "조건", "WORKOUT", "FIRST_RECORD", 1, null),
            )
        val content = GrowthSamples.ongoing.copy(badges = badges).toDetailContent()
        assertEquals(listOf("D3"), content.dietMilestones.map { it.code })
        assertEquals(listOf("W1"), content.workoutMilestones.map { it.code })
    }
}
