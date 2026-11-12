package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class GBadgeMedalTest {
    @Test
    fun cumulativeBadgesUseTrophyFallback() {
        listOf("VOLUME_KG", "PROTEIN_G").forEach { kind ->
            val badge = BadgeItem("UNKNOWN_$kind", "서버 표시명", LocalDate.of(2026, 11, 12), null, false, conditionKind = kind)
            assertEquals(BadgeMedalKind.RECORD, medalKindOf(badge))
            assertEquals(BadgeMedalKind.LOCKED, medalKindOf(badge.copy(earnedOn = null)))
        }
    }

    @Test
    fun `첫_기록과_식단_스트릭과_운동_스트릭의_메달이_서로_다르다`() {
        val badges =
            listOf("FIRST_RECORD" to "WORKOUT", "STREAK_DAYS" to "DIET", "STREAK_WEEKS" to "WORKOUT")
                .map { (kind, category) ->
                    GrowthBadge(kind, kind, "조건", category, kind, 1, LocalDate.of(2026, 11, 10))
                }.toItems(0, 0)
        assertEquals(
            listOf(BadgeMedalKind.RECORD, BadgeMedalKind.DIET, BadgeMedalKind.WORKOUT),
            badges.map(::medalKindOf),
        )
        assertEquals(List(3) { BadgeMedalKind.LOCKED }, badges.map { medalKindOf(it.copy(earnedOn = null)) })
    }

    /** 서버에 PR 뱃지 정의가 남아 있어도 화면 모델로 들어오지 않는다(S15P31E101-635) */
    @Test
    fun `남아_있는_PR_뱃지는_메달을_고를_일이_없다`() {
        val items =
            listOf(GrowthBadge("WORKOUT_PR_1", "첫 PR", "조건", "WORKOUT", "PR_COUNT", 1, LocalDate.of(2026, 11, 10)))
                .toItems(0, 0)
        assertEquals(emptyList<BadgeItem>(), items)
    }
}
