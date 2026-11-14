package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.math.PI

/** 정원 길의 규칙을 그리는 코드와 떼어 값으로 확인한다. */
class GrowthGardenTest {
    private val day = LocalDate.of(2026, 10, 21)

    @Test
    fun weeklyGoalGrowsTreeAndDietGrowsBush() {
        BlockKind.entries.filter { it != BlockKind.TODAY }.forEach { kind ->
            assertEquals(GardenPlant.TREE, gardenPlant(PathBlock(day, kind, WorkoutBlockMark.WEEKLY_GOAL)))
        }
        assertEquals(GardenPlant.BUSH, gardenPlant(PathBlock(day, BlockKind.DONE)))
        assertEquals(GardenPlant.BUSH, gardenPlant(PathBlock(day, BlockKind.DONE, WorkoutBlockMark.RECORDED)))
    }

    @Test
    fun workoutOnlyMissedUnknownAndTodayGrowNothing() {
        listOf(BlockKind.MISSED, BlockKind.UNKNOWN).forEach { kind ->
            listOf(WorkoutBlockMark.NONE, WorkoutBlockMark.RECORDED).forEach { workout ->
                assertEquals(GardenPlant.NONE, gardenPlant(PathBlock(day, kind, workout)))
            }
        }
        // 오늘은 아직 끝나지 않은 날이라 주간 목표를 채웠어도 식물을 키우지 않는다
        WorkoutBlockMark.entries.forEach { workout ->
            assertEquals(GardenPlant.NONE, gardenPlant(PathBlock(day, BlockKind.TODAY, workout)))
        }
    }

    @Test
    fun clayOutlineIsFixedByDate() {
        assertEquals(clayWobble(day), clayWobble(LocalDate.of(2026, 10, 21)))
        assertNotEquals(clayWobble(day), clayWobble(day.plusDays(1)))
    }

    @Test
    fun clayOutlineStaysCloseToEllipse() {
        (0 until 30).forEach { offset ->
            val wobble = clayWobble(day.plusDays(offset.toLong()))
            (0 until 72).forEach { k ->
                val m = wobble.radiusAt((2 * PI * k / 72).toFloat())
                assertTrue("반지름 배율이 5%를 넘었다: $m", m in 0.95f..1.05f)
            }
        }
    }

    @Test
    fun clayLookFollowsDesignRule() {
        assertEquals(ClayLook.PLAIN, clayLook(PathBlock(day, BlockKind.MISSED)))
        assertEquals(ClayLook.PLAIN, clayLook(PathBlock(day, BlockKind.UNKNOWN)))
        assertEquals(ClayLook.BLUE, clayLook(PathBlock(day, BlockKind.DONE)))
        assertEquals(ClayLook.BLUE, clayLook(PathBlock(day, BlockKind.MISSED, WorkoutBlockMark.RECORDED)))
        assertEquals(ClayLook.TODAY, clayLook(PathBlock(day, BlockKind.TODAY)))
        assertEquals(ClayLook.TODAY, clayLook(PathBlock(day, BlockKind.TODAY, WorkoutBlockMark.RECORDED)))
        assertEquals(ClayLook.GOLD, clayLook(PathBlock(day, BlockKind.TODAY, WorkoutBlockMark.WEEKLY_GOAL)))
        // 오늘은 식단 판정 전이라 식단 표시가 없고, 운동 기록이 있으면 덤벨만 남는다
        assertEquals(StreakMark.WORKOUT, PathBlock(day, BlockKind.TODAY, WorkoutBlockMark.RECORDED).streakMark())
        assertEquals(StreakMark.NONE, PathBlock(day, BlockKind.TODAY).streakMark())
    }

    @Test
    fun returnToTodayShowsWhenTodayIsLostOrKkugiLeft() {
        assertFalse(showReturnToToday(allowed = true, todayOutOfView = false, standingIndex = 5, todayIndex = 5))
        assertTrue(showReturnToToday(allowed = true, todayOutOfView = true, standingIndex = 5, todayIndex = 5))
        assertTrue(showReturnToToday(allowed = true, todayOutOfView = false, standingIndex = 2, todayIndex = 5))
    }

    @Test
    fun returnToTodayHidesDuringAutomaticWalk() {
        assertFalse(showReturnToToday(allowed = false, todayOutOfView = true, standingIndex = 2, todayIndex = 5))
    }
}
