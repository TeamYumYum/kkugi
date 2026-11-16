package com.nyamnyam.feature.growth.ui.badges

import com.nyamnyam.feature.growth.data.model.GrowthBadge
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.WorkoutStreak
import com.nyamnyam.feature.growth.ui.growthhome.toContent
import com.nyamnyam.feature.growth.ui.streakdetail.toDetailContent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class BadgeItemTest {
    private val workout = GrowthBadge("W12", "운동 12주", "조건", "WORKOUT", "STREAK_WEEKS", 12, null)

    @Test
    fun workoutRemainingIsCountedInWeeks() {
        val item = listOf(workout).toItems(dietStreakDays = 100, workoutStreakWeeks = 4).single()

        assertEquals(8, item.remaining)
        assertEquals("주", item.streakUnit)
        assertFalse(item.earned)
        assertFalse(item.awaitingJudgment)
    }

    @Test
    fun metWorkoutThresholdButNotAwardedShowsAwaitingJudgment() {
        listOf(4, 5).forEach { current ->
            val item = listOf(workout.copy(threshold = 4)).toItems(0, current).single()

            assertTrue(item.awaitingJudgment)
            assertFalse(item.earned)
            assertNull(item.remaining)
            assertEquals("주", item.streakUnit)
            assertEquals("지급 판정을 기다리고 있어요", BadgeTexts.status(item))
        }
    }

    @Test
    fun earnedAndNonStreakBadgesHaveNoRemainingOrUnit() {
        val badges =
            listOf(
                workout.copy(earnedOn = LocalDate.of(2026, 10, 21)),
                workout.copy(category = "DIET", conditionKind = "STREAK_DAYS", earnedOn = LocalDate.of(2026, 10, 21)),
                workout.copy(conditionKind = "FIRST_RECORD"),
                workout.copy(conditionKind = "STREAK_DAYS"),
                workout.copy(category = "PR"),
                workout.copy(threshold = 0),
                workout.copy(threshold = -1),
            )

        badges.toItems(100, 100).forEach { item ->
            assertNull(item.remaining)
            assertNull(item.streakUnit)
            assertFalse(item.awaitingJudgment)
        }
    }

    @Test
    fun collectionAndGrowthPathUseCurrentWorkoutWeeks() {
        val summary =
            GrowthSamples.ongoing.copy(
                workoutStreak = WorkoutStreak(4, 26, null),
                badges = listOf(workout),
            )

        listOf(summary.toBadges(), summary.toContent().badges, summary.toDetailContent().workoutMilestones).forEach { items ->
            assertEquals(8, items.single().remaining)
            assertEquals("주", items.single().streakUnit)
        }
    }

    @Test
    fun notStartedCountsWorkoutFromZero() {
        val summary =
            GrowthSamples.ongoing.copy(
                started = false,
                workoutStreak = WorkoutStreak(4, 26, null),
                badges = listOf(workout),
            )

        listOf(summary.toBadges(), summary.toContent().badges, summary.toDetailContent().workoutMilestones).forEach { items ->
            assertEquals(12, items.single().remaining)
            assertEquals("주", items.single().streakUnit)
        }
    }

    /** 서버에 PR 배지 정의가 남아 있어도 화면 모델로 내보내지 않는다(S15P31E101-635) */
    @Test
    fun `PR_배지는_화면_모델에서_빠진다`() {
        assertTrue(listOf(prBadge(), prBadge(5)).toItems(100, 100).isEmpty())
    }

    @Test
    fun `받은_개수에_PR_배지가_들어가지_않는다`() {
        val items = listOf(workout, prBadge().copy(earnedOn = LocalDate.of(2026, 11, 10))).toItems(0, 0)
        assertEquals(0, earnedCount(items))
    }

    @Test
    fun `다음_단계는_같은_조건_종류에서_고른다`() {
        val earned = workout.copy(code = "W1", name = "운동 1주", threshold = 1, earnedOn = LocalDate.of(2026, 11, 10))
        val items = listOf(earned, workout).toItems(0, 0)
        assertEquals("운동 12주", items.nextAfter(items[0])?.name)
        assertEquals("운동 1주 배지를 받았어요", BadgeTexts.earnedTitle(items[0]))
    }

    @Test
    fun `스트릭_배지의_다음_단계에_PR이_끼지_않는다`() {
        val items = listOf(workout.copy(threshold = 4, earnedOn = LocalDate.of(2026, 11, 10)), prBadge(), workout).toItems(0, 0)
        assertEquals("운동 12주", items.nextAfter(items[0])?.name)
    }

    private fun prBadge(threshold: Int = 1) =
        GrowthBadge("PR_$threshold", if (threshold == 1) "첫 PR" else "PR ${threshold}회", "조건", "WORKOUT", "PR_COUNT", threshold, null)

    // T5(S15P31E101-730). 상세 시트가 쓰는 서버 기준값을 그대로 옮긴다
    @Test
    fun thresholdIsCarriedOver() {
        assertEquals(12, listOf(workout.copy(threshold = 12)).toItems(0, 0).single().threshold)
    }
}
