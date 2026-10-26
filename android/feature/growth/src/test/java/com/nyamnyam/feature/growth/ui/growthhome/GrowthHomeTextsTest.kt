package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** 성장 탭 문구가 숫자에 따라 바르게 바뀌는지 확인한다(REQ-GROWTH-06·13). */
class GrowthHomeTextsTest {
    @Test
    fun cardValuesFollowStreaks() {
        // 플랜 S15P31E101-253 T11. 숫자 카드의 값
        assertEquals("7일째", GrowthHomeTexts.dietStreakValue(7))
        assertEquals("오늘 시작", GrowthHomeTexts.dietStreakValue(0))
        assertEquals("2주째", GrowthHomeTexts.workoutStreakValue(2))
        assertEquals("이번 주 시작", GrowthHomeTexts.workoutStreakValue(0))
    }

    @Test
    fun dietCaptionFollowsStreakDays() {
        assertEquals("오늘 목표를 지키면 8일째가 돼요.", GrowthHomeTexts.dietStreakCaption(7))
        assertEquals("오늘 목표를 지키면 식단 스트릭이 시작돼요.", GrowthHomeTexts.dietStreakCaption(0))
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
    fun blockLabelsAndPathDescription() {
        assertEquals("10/21", GrowthHomeTexts.blockLabel(PathBlock(LocalDate.of(2026, 10, 21), BlockKind.DONE)))
        assertEquals("오늘", GrowthHomeTexts.blockLabel(PathBlock(LocalDate.of(2026, 10, 22), BlockKind.TODAY)))

        // 플랜 S15P31E101-253 설계 결정 13. 블럭 길 전체를 한 문장으로 읽는다
        val content =
            GrowthHomeContent(
                dietStreakDays = 7,
                path = emptyList(),
                pathStartsAtBeginning = false,
                workoutStreakWeeks = 3,
                workoutAchievedThisWeek = true,
            )
        assertEquals("최근 기록 블럭 길. 식단 스트릭 7일째. 이번 주 운동 목표 달성", GrowthHomeTexts.pathDescription(content))
        assertEquals(
            "최근 기록 블럭 길. 식단 스트릭 오늘 시작",
            GrowthHomeTexts.pathDescription(content.copy(dietStreakDays = 0, workoutAchievedThisWeek = false)),
        )
        assertEquals("식단 스트릭 7일째, 자세히 보기", GrowthHomeTexts.cardDescription("식단 스트릭", "7일째"))
    }
}
