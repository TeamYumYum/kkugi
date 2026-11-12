package com.nyamnyam.feature.growth.ui.streakdetail

import com.nyamnyam.feature.growth.data.model.DietStreak
import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.ui.badges.BadgeTexts
import com.nyamnyam.feature.growth.ui.badges.toItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakDetailContentTest {
    @Test
    fun workoutMilestonesComeFromServerBadges() {
        val today = GrowthSamples.ongoing.today
        val badges =
            listOf(26, 1, 12, 4).mapIndexed { index, weeks ->
                GrowthBadge("SERVER_$index", "서버 운동 $weeks", "조건", "WORKOUT", "STREAK_WEEKS", weeks, if (index < 2) today else null)
            }
        val content = GrowthSamples.ongoing.copy(badges = badges).toDetailContent()

        assertEquals(4, content.workoutMilestones.size)
        assertEquals(badges.map { it.code }, content.workoutMilestones.map { it.code })
        assertEquals(badges.map { it.name }, content.workoutMilestones.map { it.name })
        assertEquals(badges.map { it.earnedOn }, content.workoutMilestones.map { it.earnedOn })
        assertEquals(listOf(true, true, false, false), content.workoutMilestones.map { it.earned })
    }

    @Test
    fun workoutMilestonesExcludeOtherCategories() {
        val workout = GrowthBadge("W4", "운동 4주", "조건", "WORKOUT", "STREAK_WEEKS", 4, null)
        val badges =
            listOf(
                workout.copy(code = "D4", category = "DIET", conditionKind = "STREAK_DAYS"),
                workout,
                workout.copy(code = "PR", category = "PR"),
                workout.copy(code = "FIRST", conditionKind = "FIRST_RECORD"),
                workout.copy(code = "DAYS", conditionKind = "STREAK_DAYS"),
                workout.copy(code = "ZERO", threshold = 0),
                workout.copy(code = "NEGATIVE", threshold = -1),
            )

        assertEquals(
            listOf(workout.code),
            GrowthSamples.ongoing
                .copy(badges = badges)
                .toDetailContent()
                .workoutMilestones
                .map { it.code },
        )
    }

    @Test
    fun dietMilestonesComeFromServerBadges() {
        val today = GrowthSamples.ongoing.today
        val badges =
            listOf(41, 5, 17, 103).mapIndexed { index, threshold ->
                GrowthBadge("CUSTOM_$index", "서버 식단 $threshold", "조건", "DIET", "STREAK_DAYS", threshold, if (index < 2) today else null)
            }
        val content = GrowthSamples.ongoing.copy(badges = badges).toDetailContent()

        assertEquals(badges.map { it.code }, content.dietMilestones.map { it.code })
        assertEquals(badges.map { it.name }, content.dietMilestones.map { it.name })
        assertEquals(listOf(true, true, false, false), content.dietMilestones.map { it.earned })
    }

    @Test
    fun dietMilestonesExcludeOtherCategories() {
        val diet = GrowthBadge("DIET_CUSTOM", "식단", "조건", "DIET", "STREAK_DAYS", 19, null)
        val summary =
            GrowthSamples.ongoing.copy(
                badges = listOf(diet.copy(category = "WORKOUT"), diet, diet.copy(category = "PR")),
            )

        assertEquals(listOf(diet.code), summary.toDetailContent().dietMilestones.map { it.code })
    }

    @Test
    fun remainingComesFromServerValue() {
        val badge = GrowthBadge("DIET_30", "식단 30일", "조건", "DIET", "STREAK_DAYS", 30, null)
        val summary =
            GrowthSamples.ongoing.copy(
                dietStreak = DietStreak(7, 40, emptyMap()),
                badges = listOf(badge),
            )

        assertEquals(
            23,
            summary
                .toDetailContent()
                .dietMilestones
                .single()
                .remaining,
        )
        assertEquals(summary.badges.toItems(7, summary.workoutStreak.weeks), summary.toDetailContent().dietMilestones)
    }

    @Test
    fun notStartedHidesStoredResults() {
        val content = GrowthSamples.ongoing.copy(started = false).toDetailContent()

        assertEquals(0, content.dietCurrent)
        assertEquals(0, content.dietBest)
        assertEquals(0, content.workoutCurrent)
        assertEquals(0, content.workoutBest)
    }

    // 리뷰 F1. 조건을 이미 채웠는데 서버가 아직 주지 않았으면 남은 일수 대신 기다리는 중이라고 한다.
    // 보정 규칙(남은 일수 최소 1) 때문에 "1일 남았어요"가 나오면 거짓이 된다
    @Test
    fun metThresholdButNotAwardedShowsAwaitingJudgment() {
        val badge = GrowthBadge("DIET_7", "식단 7일", "조건", "DIET", "STREAK_DAYS", 7, null)
        val summary =
            GrowthSamples.ongoing.copy(
                dietStreak = DietStreak(7, 40, emptyMap()),
                badges = listOf(badge),
            )

        val milestone = summary.toDetailContent().dietMilestones.single()

        assertTrue(milestone.awaitingJudgment)
        assertEquals(BadgeTexts.AWAITING_JUDGMENT, BadgeTexts.status(milestone))
    }
}
