package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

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
    fun `모음_안내가_없어진_PR_배지를_말하지_않는다`() {
        assertFalse(BadgeTexts.COLLECTION_HINT.contains("PR"))
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("첫 식사"))
        assertTrue(BadgeTexts.COLLECTION_HINT.contains("첫 운동"))
        assertFalse(BadgeTexts.COLLECTION_HINT.any { it.isDigit() })
    }

    // T4(S15P31E101-730). 못 받은 배지의 받는 방법은 조건 종류와 기준값으로 만든다. 모르는 종류는 서버 설명을 쓴다
    @Test
    fun howToEarnByConditionKind() {
        fun item(
            category: String,
            kind: String,
            threshold: Int,
        ) = listOf(GrowthBadge("X", "이름", "서버 설명", category, kind, threshold, null)).toItems(0, 0).single()

        assertEquals("첫 식사를 기록하면 받아요", BadgeTexts.howToEarn(item("DIET", "FIRST_RECORD", 1)))
        assertEquals("첫 운동을 완료하고 기록하면 받아요", BadgeTexts.howToEarn(item("WORKOUT", "FIRST_RECORD", 1)))
        assertEquals("식단 목표를 7일 연속 달성하면 받아요", BadgeTexts.howToEarn(item("DIET", "STREAK_DAYS", 7)))
        assertEquals("주간 운동 목표를 26주 연속 달성하면 받아요", BadgeTexts.howToEarn(item("WORKOUT", "STREAK_WEEKS", 26)))
        assertEquals("누적 운동 볼륨 500,000kg을 달성하면 받아요", BadgeTexts.howToEarn(item("WORKOUT", "VOLUME_KG", 500000)))
        assertEquals("단백질을 누적 50,000g 기록하면 받아요", BadgeTexts.howToEarn(item("DIET", "PROTEIN_G", 50000)))
        assertEquals("서버 설명", BadgeTexts.howToEarn(item("DIET", "NEW_KIND", 3)))
        // 받은 배지는 서버 설명을 그대로 쓴다
        val earned = listOf(GrowthBadge("E", "이름", "서버 설명", "DIET", "PROTEIN_G", 500, LocalDate.of(2026, 11, 4))).toItems(0, 0).single()
        assertEquals("서버 설명", BadgeTexts.condition(earned))
        assertEquals("아직 받지 못했어요", BadgeTexts.detailStatus(item("WORKOUT", "VOLUME_KG", 1000)))
        // 칸의 둘째 줄은 한 줄에 들어가는 짧은 말만 쓴다
        assertEquals("11월 4일", BadgeTexts.cellStatus(earned))
        val awaiting =
            listOf(GrowthBadge("W", "운동 4주", "설명", "WORKOUT", "STREAK_WEEKS", 4, null))
                .toItems(dietStreakDays = 0, workoutStreakWeeks = 5)
                .single()
        assertEquals("곧 받아요", BadgeTexts.cellStatus(awaiting))
        assertEquals(BadgeTexts.AWAITING_JUDGMENT, BadgeTexts.detailStatus(awaiting))
    }
}
