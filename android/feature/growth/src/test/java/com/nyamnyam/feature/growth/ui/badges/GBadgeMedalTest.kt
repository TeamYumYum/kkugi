package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GBadgeMedalTest {
    @Test
    fun `PR과_첫_기록과_스트릭의_메달이_서로_다르다`() {
        val badges =
            listOf("PR_COUNT", "FIRST_RECORD", "STREAK_WEEKS")
                .map {
                    GrowthBadge(it, it, "조건", "WORKOUT", it, 1, LocalDate.of(2026, 11, 10))
                }.toItems(0, 0)
        assertEquals(listOf(BadgeMedalKind.PR, BadgeMedalKind.RECORD, BadgeMedalKind.WORKOUT), badges.map(::medalKindOf))
        assertEquals(List(3) { BadgeMedalKind.LOCKED }, badges.map { medalKindOf(it.copy(earnedOn = null)) })
    }
}
