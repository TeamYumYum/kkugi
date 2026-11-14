package com.nyamnyam.feature.growth.ui.growthhome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 스트릭 카드 숫자 자리가 한 줄에 담을 수 있는 글자 수 */
private const val MAX_CARD_VALUE_LENGTH = 6

/** 성장 탭 문구가 숫자에 따라 바르게 바뀌는지 확인한다(REQ-GROWTH-06·13). */
class GrowthHomeTextsTest {
    @Test
    fun cardValuesFollowStreaks() {
        // 플랜 S15P31E101-253 T11. 숫자 카드의 값
        assertEquals("7일째", GrowthHomeTexts.dietStreakValue(7))
        assertEquals("0일째", GrowthHomeTexts.dietStreakValue(0))
        assertEquals("2주째", GrowthHomeTexts.workoutStreakValue(2))
        assertEquals("0주째", GrowthHomeTexts.workoutStreakValue(0))
    }

    /**
     * 숫자 자리 문구가 한 줄에 들어갈 모양인지 본다.
     *
     * <p>스트릭 카드는 가로 반 칸이라 띄어 쓴 말을 넣으면 그 자리에서 두 줄로 깨진다(S15P31E101-551).
     * 줄바꿈 자체는 Robolectric이 실제 글꼴로 재지 않아 화면 테스트로 잡히지 않는다.
     * 그래서 띄어쓰기가 없는지와 길이로 막는다.
     */
    @Test
    fun cardValuesStayOnOneLine() {
        val values =
            listOf(
                GrowthHomeTexts.dietStreakValue(0),
                GrowthHomeTexts.dietStreakValue(100),
                GrowthHomeTexts.workoutStreakValue(0),
                GrowthHomeTexts.workoutStreakValue(26),
            )
        values.forEach {
            assertFalse("숫자 자리에 띄어쓰기가 있으면 그 자리에서 줄이 바뀐다: $it", it.contains(" "))
            assertTrue("숫자 자리가 너무 길다: $it", it.length <= MAX_CARD_VALUE_LENGTH)
        }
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
    fun blockDescriptionsDistinguishMissedFromUnknownForEveryWorkoutMark() {
        val block = PathBlock(LocalDate.of(2026, 10, 21), BlockKind.MISSED)
        val workouts =
            mapOf(
                WorkoutBlockMark.NONE to "운동 표시 없음",
                WorkoutBlockMark.RECORDED to "덤벨 운동 기록",
                WorkoutBlockMark.WEEKLY_GOAL to "황금 블럭, 주간 운동 목표 달성",
            )
        workouts.forEach { (workout, description) ->
            assertEquals("10/21 수, 식단 미달성, $description", GrowthHomeTexts.blockDescription(block.copy(workout = workout)))
            assertEquals(
                "10/21 수, 식단 판정 없음, $description",
                GrowthHomeTexts.blockDescription(block.copy(kind = BlockKind.UNKNOWN, workout = workout)),
            )
        }
    }

    @Test
    fun blockLabelsAndPathDescription() {
        // 블럭 아래 두 줄 날짜. 위 줄은 요일(오늘은 "오늘"), 아래 줄은 월/일이다
        assertEquals("수", GrowthHomeTexts.blockWeekday(LocalDate.of(2026, 10, 21), today = false))
        assertEquals("오늘", GrowthHomeTexts.blockWeekday(LocalDate.of(2026, 10, 22), today = true))
        assertEquals("10/21", GrowthHomeTexts.blockDate(LocalDate.of(2026, 10, 21)))

        // 플랜 S15P31E101-253 설계 결정 13. 블럭 길 전체를 한 문장으로 읽는다
        val content =
            GrowthHomeContent(
                dietStreakDays = 7,
                path = emptyList(),
                pathStartsAtBeginning = false,
                workoutStreakWeeks = 3,
                workoutAchievedThisWeek = true,
                dietLongestDays = 7,
            )
        assertEquals("최근 기록 블럭 길. 식단 스트릭 7일째. 이번 주 운동 목표 달성", GrowthHomeTexts.pathDescription(content))
        assertEquals(
            "최근 기록 블럭 길. 식단 스트릭 0일째",
            GrowthHomeTexts.pathDescription(content.copy(dietStreakDays = 0, workoutAchievedThisWeek = false)),
        )
        assertEquals("식단 스트릭 7일째, 자세히 보기", GrowthHomeTexts.cardDescription("식단 스트릭", "7일째"))
        // G 화면은 칸 안의 의미를 지우므로 목표 안내를 설명에 넣는다. 넣지 않으면 다음 목표를 들을 수 없다(리뷰 F1)
        assertEquals(
            "식단 스트릭 7일째. 오늘 목표를 지키면 8일째가 돼요. 자세히 보기",
            GrowthHomeTexts.cardDescription("식단 스트릭", "7일째", GrowthHomeTexts.dietStreakCaption(7)),
        )
    }

    // 플랜 S15P31E101-260 T18. 새 최고 기록 소식에는 최고 기록 숫자를 쓰지 않는다. 최고 기록은 스트릭 상세에만 둔다(Q-GROWTH-05, 설계 결정 5)
    @Test
    fun recordNewsHasNoBestRecordNumber() {
        val news = GrowthNews.DietNewRecord
        assertEquals("식단 최고 기록을 새로 썼어요", GrowthHomeTexts.newsTitle(news))
        assertFalse(GrowthHomeTexts.newsTitle(news).any { it.isDigit() })
        assertFalse(GrowthHomeTexts.newsBody(news).any { it.isDigit() })
    }

    // 플랜 S15P31E101-260 T18. 끊긴 날 위로는 이어 온 일수만 쓴다. 이 숫자는 스트릭 카드가 더는 보여 주지 않는 값이다
    @Test
    fun comfortNewsKeepsPreviousStreakDays() {
        val news = GrowthNews.DietStreakBroken(previousDays = 9)
        assertEquals("어제는 목표를 못 지켰어요", GrowthHomeTexts.newsTitle(news))
        assertEquals("9일 동안 이어 왔어요. 오늘 지키면 다시 1일부터 쌓여요.", GrowthHomeTexts.newsBody(news))
    }

    @Test
    fun workoutNewsUsesWeeklyWordingAndHidesBestRecordNumber() {
        val broken = GrowthNews.WorkoutStreakBroken(3)
        assertEquals("지난주는 운동 목표를 못 채웠어요", GrowthHomeTexts.newsTitle(broken))
        assertEquals("3주 동안 이어 왔어요. 이번 주에 채우면 다시 1주부터 쌓여요.", GrowthHomeTexts.newsBody(broken))
        assertEquals(
            "새 소식. 지난주는 운동 목표를 못 채웠어요. 3주 동안 이어 왔어요. 이번 주에 채우면 다시 1주부터 쌓여요. 운동 스트릭 자세히 보기",
            GrowthHomeTexts.newsDescription(broken),
        )
        val record = GrowthNews.WorkoutNewRecord
        assertEquals("운동 최고 기록을 새로 썼어요", GrowthHomeTexts.newsTitle(record))
        assertEquals("지금이 가장 긴 기록이에요. 스트릭 상세에서 볼 수 있어요.", GrowthHomeTexts.newsBody(record))
        assertEquals(
            "새 소식. 운동 최고 기록을 새로 썼어요. 지금이 가장 긴 기록이에요. 스트릭 상세에서 볼 수 있어요. 운동 스트릭 자세히 보기",
            GrowthHomeTexts.newsDescription(record),
        )
        assertFalse(GrowthHomeTexts.newsDescription(record).any { it.isDigit() })
    }

    // 블럭 모양만으로는 미달과 판정 없음이 같다. 요약 카드의 제목과 설명이 넷을 모두 다른 문장으로 구분해야 한다(요구사항 3.2, 리뷰 F4)
    @Test
    fun dayCardTellsAllFourDietResultsApart() {
        val date = LocalDate.of(2026, 11, 10)
        val kinds = BlockKind.entries
        assertEquals(kinds.size, kinds.map { GrowthHomeTexts.dayCardDiet(it) }.toSet().size)
        assertEquals(kinds.size, kinds.map { GrowthHomeTexts.dayCardTitle(PathBlock(date, it)) }.toSet().size)
    }
}
