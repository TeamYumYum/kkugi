package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

/** 성장 탭 문구가 숫자에 따라 바르게 바뀌는지 확인한다(REQ-GROWTH-06·13). */
class GrowthHomeTextsTest {
    @Test
    fun dietTitleAndCaptionFollowStreakDays() {
        assertEquals("식단 스트릭 7일째", GrowthHomeTexts.dietStreakTitle(7))
        assertEquals("오늘 목표를 지키면 8일째가 돼요.", GrowthHomeTexts.dietStreakCaption(7))

        assertEquals("식단 스트릭 오늘 시작", GrowthHomeTexts.dietStreakTitle(0))
        assertEquals("오늘 목표를 지키면 식단 스트릭이 시작돼요.", GrowthHomeTexts.dietStreakCaption(0))
    }

    @Test
    fun workoutTitleFollowsStreakWeeks() {
        assertEquals("운동 스트릭 2주째", GrowthHomeTexts.workoutStreakTitle(2))
        assertEquals("운동 스트릭 이번 주 시작", GrowthHomeTexts.workoutStreakTitle(0))
    }

    @Test
    fun workoutCaptionCountsRemainingInKorean() {
        assertEquals(
            "이번 주 목표 3회 중 2회 했어요. 일요일까지 한 번 더 하면 3주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 2, goal = 3, done = 2),
        )
        assertEquals(
            "이번 주 목표 3회 중 1회 했어요. 일요일까지 두 번 더 하면 1주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 0, goal = 3, done = 1),
        )
        assertEquals(
            "이번 주 목표 7회 중 2회 했어요. 일요일까지 5번 더 하면 1주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 0, goal = 7, done = 2),
        )
    }

    @Test
    fun workoutCaptionWhenGoalIsMet() {
        assertEquals(
            "이번 주 목표 3회를 채웠어요. 일요일이 지나면 3주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 2, goal = 3, done = 3),
        )
        // 목표보다 더 했어도 같은 문장이다
        assertEquals(
            "이번 주 목표 3회를 채웠어요. 일요일이 지나면 1주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 0, goal = 3, done = 4),
        )
    }

    @Test
    fun koreanTimesUsesNativeWordsUpToFour() {
        assertEquals("한 번", GrowthHomeTexts.koreanTimes(1))
        assertEquals("두 번", GrowthHomeTexts.koreanTimes(2))
        assertEquals("세 번", GrowthHomeTexts.koreanTimes(3))
        assertEquals("네 번", GrowthHomeTexts.koreanTimes(4))
        assertEquals("5번", GrowthHomeTexts.koreanTimes(5))
    }

    @Test
    fun dayCellLabelsAndDescriptions() {
        val done = WeekDayCell(MONDAY, isToday = false, mark = DayMark.DONE)
        val missed = WeekDayCell(TUESDAY, isToday = false, mark = DayMark.MISSED)
        val today = WeekDayCell(WEDNESDAY, isToday = true, mark = DayMark.IN_PROGRESS)
        val empty = WeekDayCell(THURSDAY, isToday = false, mark = DayMark.EMPTY)

        assertEquals("월", GrowthHomeTexts.dayLabel(done))
        assertEquals("오늘", GrowthHomeTexts.dayLabel(today))

        assertEquals("월요일, 목표 달성", GrowthHomeTexts.dayCellDescription(done, doneDescription = "목표 달성"))
        assertEquals("화요일, 못 지킨 날", GrowthHomeTexts.dayCellDescription(missed, doneDescription = "목표 달성"))
        assertEquals("오늘, 진행 중", GrowthHomeTexts.dayCellDescription(today, doneDescription = "목표 달성"))
        assertEquals("목요일", GrowthHomeTexts.dayCellDescription(empty, doneDescription = "목표 달성"))
        // 운동 칸은 채운 뜻이 다르다
        assertEquals(
            "오늘, 운동한 날",
            GrowthHomeTexts.dayCellDescription(WeekDayCell(WEDNESDAY, isToday = true, mark = DayMark.DONE), doneDescription = "운동한 날"),
        )
    }
}
