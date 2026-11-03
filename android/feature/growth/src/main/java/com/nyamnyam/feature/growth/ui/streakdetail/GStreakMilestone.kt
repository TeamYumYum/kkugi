package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.GrowthSummary

data class GStreakMilestone(
    val name: String,
    val remainingDays: Int,
)

/** 일 단위 조건이 확인되는 서버 뱃지만 사용한다. 지급 전 0일은 판정 대기로 표시한다. */
internal fun GrowthSummary.nextDietMilestone(): GStreakMilestone? {
    val next = badges.filter { it.isDietStreak && it.earnedOn == null }.minByOrNull { it.threshold } ?: return null
    val current = if (started) dietStreak.days else 0
    return GStreakMilestone(next.name, (next.threshold - current).coerceAtLeast(0))
}
