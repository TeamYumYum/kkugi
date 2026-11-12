package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BadgeTextsTest {
    @Test
    fun cumulativeRemainingUsesUnitsAndGrouping() {
        listOf("VOLUME_KG" to "1,000kg 남았어요", "PROTEIN_G" to "1,000g 남았어요").forEach { (kind, expected) ->
            val badge = BadgeItem(kind, "표시명", null, 1000, false, conditionKind = kind)
            assertEquals(expected, BadgeTexts.status(badge))
            assertEquals("아직이에요", BadgeTexts.status(badge.copy(remaining = null)))
            assertEquals("받았어요", BadgeTexts.status(badge.copy(earnedOn = java.time.LocalDate.of(2026, 11, 12))))
            assertEquals(BadgeTexts.AWAITING_JUDGMENT, BadgeTexts.status(badge.copy(awaitingJudgment = true)))
        }
        val protein = BadgeItem("P", "단백질", null, 15000, false, conditionKind = "PROTEIN_G")
        assertEquals("15,000g 남았어요", BadgeTexts.status(protein))
    }

    @Test
    fun cumulativeProgressIsNotInvented() {
        listOf("VOLUME_KG" to "WORKOUT", "PROTEIN_G" to "DIET").forEach { (kind, category) ->
            val badge = listOf(GrowthBadge(kind, "서버 표시명", "조건", category, kind, 1000, null)).toItems(100, 100).single()
            assertEquals(null, badge.remaining)
            assertEquals("아직이에요", BadgeTexts.status(badge))
        }
    }

    @Test
    fun collectionHintIncludesCumulativeBadges() {
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("누적 운동 볼륨"))
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("단백질"))
        assertFalse(BadgeTexts.COLLECTION_HINT.contains("PR"))
    }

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
