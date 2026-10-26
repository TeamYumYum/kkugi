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
    fun kkugiTitleHasNoNickname() {
        // 플랜 S15P31E101-148 D1. 닉네임은 성장 조회 API가 주지 않는다
        assertEquals("나의 꾸기", GrowthHomeTexts.kkugiTitle())
    }

    @Test
    fun workoutCaptionBeforeAchievingTellsNextWeeks() {
        // 플랜 S15P31E101-245 T8. 목표를 채우면 주가 끝나기를 기다리지 않고 바로 늘어난다(REQ-GROWTH-13).
        // 목표 횟수와 이번 주 운동 횟수는 서버가 주지 않아 문구에 넣지 않는다(플랜 S15P31E101-148 D2)
        assertEquals(
            "이번 주 운동 목표를 채우면 바로 3주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 2, achievedThisWeek = false),
        )
        assertEquals(
            "이번 주 운동 목표를 채우면 바로 1주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 0, achievedThisWeek = false),
        )
    }

    @Test
    fun workoutCaptionAfterAchieving() {
        // 플랜 S15P31E101-245 T9. 채운 주는 이미 주수에 들어 있으므로 다음 주에 채웠을 때의 주수를 알려 준다
        assertEquals(
            "이번 주 운동 목표를 채웠어요. 다음 주에도 채우면 4주째가 돼요.",
            GrowthHomeTexts.workoutStreakCaption(weeks = 3, achievedThisWeek = true),
        )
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
        // 채운 칸의 뜻은 넘겨받은 말을 그대로 쓴다
        assertEquals("월요일, 기록한 날", GrowthHomeTexts.dayCellDescription(done, doneDescription = "기록한 날"))
    }
}
