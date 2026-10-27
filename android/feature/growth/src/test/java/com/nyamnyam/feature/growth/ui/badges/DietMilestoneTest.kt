package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 플랜 S15P31E101-260 T15~T17·T19. 식단 연속 뱃지를 정하는 규칙(REQ-GROWTH-08, 설계 결정 7).
 * 서버에 뱃지를 저장하지 않고 최고 기록만으로 정한다.
 */
class DietMilestoneTest {
    // T15. 최고 기록이 마일스톤에 이르면 받은 뱃지다
    @Test
    fun earnedWhenLongestReachesMilestone() {
        val badges = dietBadges(days = 12, longestDays = 12)

        assertEquals(listOf(3, 7, 30, 100), badges.map { it.days })
        assertTrue(badges[0].earned)
        assertTrue(badges[1].earned)
        assertFalse(badges[2].earned)
        assertFalse(badges[3].earned)
        assertEquals(2, earnedCount(badges))
    }

    // T16. 스트릭이 끊겨 0일이 되어도 받은 뱃지는 그대로다. 최고 기록은 줄지 않기 때문이다(모델 문서 규칙 4)
    @Test
    fun earnedBadgesSurviveBrokenStreak() {
        val badges = dietBadges(days = 0, longestDays = 12)

        assertEquals(2, earnedCount(badges))
        assertTrue(badges[1].earned)
    }

    // T17. 잠긴 뱃지는 지금 스트릭에서 며칠 더 가야 하는지를 센다. 받은 뱃지는 0이다
    @Test
    fun lockedBadgeCountsFromCurrentStreak() {
        val badges = dietBadges(days = 9, longestDays = 12)

        assertEquals(0, badges[1].remainingDays)
        assertEquals(21, badges[2].remainingDays)
        assertEquals(91, badges[3].remainingDays)
    }

    // T19. 뱃지 문구는 마일스톤과 상태를 그대로 쓴다. 최고 기록 숫자는 쓰지 않는다(Q-GROWTH-05)
    @Test
    fun badgeLabelsMatchMilestones() {
        val badges = dietBadges(days = 9, longestDays = 12)

        assertEquals("3일 연속", BadgeTexts.label(badges[0]))
        assertEquals("받았어요", BadgeTexts.status(badges[0]))
        assertEquals("100일 연속", BadgeTexts.label(badges[3]))
        assertEquals("91일 남았어요", BadgeTexts.status(badges[3]))
        assertEquals("30일 연속 뱃지, 21일 남았어요", BadgeTexts.description(badges[2]))
        assertEquals("뱃지 2개 받았어요", BadgeTexts.sectionTitle(earnedCount(badges)))
        assertEquals("뱃지", BadgeTexts.sectionTitle(0))
    }

    // 꾸기를 받기 전에는 서버가 보관해 둔 값이 있어도 아무 뱃지도 받지 않은 것으로 본다
    @Test
    fun notStartedHasNoBadges() {
        assertEquals(0, earnedCount(GrowthSamples.notStarted.toBadges()))
        assertEquals(2, earnedCount(GrowthSamples.ongoing.toBadges()))
    }
}
