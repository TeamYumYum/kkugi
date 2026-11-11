package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeTextsTest {
    @Test
    fun statusUsesStreakUnit() {
        val badges =
            listOf(
                GrowthBadge("D30", "식단 30일", "조건", "DIET", "STREAK_DAYS", 30, null),
                GrowthBadge("W12", "운동 12주", "조건", "WORKOUT", "STREAK_WEEKS", 12, null),
            ).toItems(dietStreakDays = 7, workoutStreakWeeks = 4)

        assertEquals("23일 남았어요", BadgeTexts.status(badges[0]))
        assertEquals("8주 남았어요", BadgeTexts.status(badges[1]))
    }

    @Test
    fun `모음_안내가_없어진_PR_뱃지를_말하지_않는다`() {
        assertFalse(BadgeTexts.COLLECTION_HINT.contains("PR"))
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("첫 식사"))
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("첫 운동"))
        assertFalse(BadgeTexts.COLLECTION_HINT.any { it.isDigit() })
    }
}
