package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.ui.badges.BadgeItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** 플랜 S15P31E101-301 T1~T5. 받은 뱃지 가운데 무엇을 띄우고 무엇을 본 것으로 적을지 정하는 규칙(설계 결정 3~5). */
class BadgeAnnounceTest {
    // T1. 아직 띄우지 않은 것 가운데 먼저 받은 쪽을 띄운다
    @Test
    fun firstUnseenEarnedBadgeIsAnnounced() {
        val announcement = announceOf(listOf(badge("DIET_7", earnedOn = d(21)), badge("DIET_3", earnedOn = d(19))), shown = emptySet())

        assertEquals("DIET_3", announcement.badge?.code)
        assertEquals(setOf("DIET_3"), announcement.toRemember)
    }

    // T2. 이미 띄운 뱃지는 다시 띄우지 않는다
    @Test
    fun seenBadgeIsNotAnnounced() {
        val badges = listOf(badge("DIET_3", earnedOn = d(19)), badge("DIET_7", earnedOn = d(21)))

        val announcement = announceOf(badges, shown = setOf("DIET_3", "DIET_7"))

        assertNull(announcement.badge)
        assertEquals(emptySet<String>(), announcement.toRemember)
    }

    // T3. 받지 못한 뱃지는 후보가 아니다. 화면이 스트릭으로 받았다고 추정하지 않는다(ADR-0016)
    @Test
    fun unearnedBadgeIsNeverAnnounced() {
        val announcement = announceOf(listOf(badge("DIET_30", earnedOn = null)), shown = emptySet())

        assertNull(announcement.badge)
        assertEquals(emptySet<String>(), announcement.toRemember)
    }

    // T4. 적은 적이 없으면 띄우지 않고 지금 받은 것을 모두 본 것으로 적는다(설계 결정 3)
    @Test
    fun noMemoryMarksAllSeenWithoutAnnouncing() {
        val badges = listOf(badge("DIET_3", earnedOn = d(19)), badge("DIET_7", earnedOn = d(21)), badge("DIET_30", earnedOn = null))

        val announcement = announceOf(badges, shown = null)

        assertNull(announcement.badge)
        assertEquals(setOf("DIET_3", "DIET_7"), announcement.toRemember)
    }

    // T5. 같은 날 받았으면 서버가 준 순서를 그대로 둔다
    @Test
    fun sameDayKeepsServerOrder() {
        val badges = listOf(badge("DIET_3", earnedOn = d(21)), badge("DIET_7", earnedOn = d(21)))

        assertEquals("DIET_3", announceOf(badges, shown = emptySet()).badge?.code)
    }

    private fun d(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    private fun badge(
        code: String,
        earnedOn: LocalDate?,
    ) = BadgeItem(code = code, name = code, earnedOn = earnedOn, remainingDays = null, top = false, category = "DIET")
}
