package com.nyamnyam.feature.home.ui.home

import com.nyamnyam.feature.home.data.FakeHomeRepository.Companion.calorieOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** 플랜 S15P31E101-194 T12~T14, T21, 플랜 S15P31E101-208 T11~T13. 홈 문구가 값에 따라 바르게 바뀌는지 확인한다(REQ-HOME-02·03·06, REQ-GROWTH-01). */
class HomeTextsTest {
    @Test
    fun streakLabels() {
        assertEquals("오늘 시작", HomeTexts.dietStreakValue(0))
        assertEquals("7일째", HomeTexts.dietStreakValue(7))
        assertEquals("이번 주 시작", HomeTexts.workoutStreakValue(0))
        assertEquals("2주째", HomeTexts.workoutStreakValue(2))
        assertEquals("식단 스트릭 7일째", HomeTexts.streakDescription(HomeTexts.DIET_STREAK_LABEL, HomeTexts.dietStreakValue(7)))
    }

    // S15P31E101-602 T12
    @Test
    fun streakChipTexts() {
        assertEquals("35일", HomeTexts.chipDays(35))
        assertEquals("13주", HomeTexts.chipWeeks(13))
        assertEquals("식단 스트릭 35일째, 운동 스트릭 13주째, 스트릭 보기", HomeTexts.streakRowDescription(35, 13))
    }

    // S15P31E101-601 T22
    @Test
    fun badgeAndOfflineSceneTexts() {
        assertEquals("오늘", HomeTexts.daysAgo(0))
        assertEquals("어제", HomeTexts.daysAgo(1))
        assertEquals("3일 전", HomeTexts.daysAgo(3))
        assertEquals("받은 배지 5개", HomeTexts.badgeCount(5))
        assertEquals(HomeTexts.NO_BADGE, HomeTexts.badgeCount(0))
        // 요약 시트와 같은 "N일 연속"으로 맞췄다(S15P31E101-654)
        assertEquals("12일 연속", HomeTexts.streakDay(12))
        assertEquals(HomeTexts.dietDays(12), HomeTexts.streakDay(12))
        assertEquals("오늘 시작", HomeTexts.streakDay(0))
        val deviceZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            assertEquals(
                "연결이 없어요. 18:12에 불러온 내용이에요",
                HomeTexts.offlineSceneBanner(Instant.parse("2026-10-21T09:12:00Z")),
            )
        } finally {
            TimeZone.setDefault(deviceZone)
        }
        assertEquals("연결이 없어요. 연결되면 불러올게요", HomeTexts.offlineSceneBanner(null))
    }

    @Test
    fun offlineBanner() {
        // 기기 시간대를 UTC로 두어, 기기 시간대로 시각을 정하는 잘못된 구현이 한국 시간대 PC에서 우연히 통과하지 않게 한다
        val deviceZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val loadedAt = Instant.parse("2026-10-21T03:05:00Z")
            assertEquals("12:05 기준", HomeTexts.offlineStamp(loadedAt))
            assertEquals("12:05 기준 정보예요. 식사 기록은 연결된 뒤에 할 수 있어요.", HomeTexts.offlineBanner(loadedAt))
        } finally {
            TimeZone.setDefault(deviceZone)
        }

        assertEquals(HomeTexts.NO_CONNECTION, HomeTexts.offlineBanner(null))
        assertFalse(HomeTexts.offlineBanner(null).contains("기준"))
    }

    @Test
    fun heroTitleByCalorie() {
        assertEquals("오늘 820kcal\n더 먹을 수 있어요", HomeTexts.heroTitle(calorieOf(intakeKcal = 1280)))
        assertEquals("오늘 0kcal\n더 먹을 수 있어요", HomeTexts.heroTitle(calorieOf(intakeKcal = 2100)))
        assertEquals("오늘 200kcal\n더 먹었어요", HomeTexts.heroTitle(calorieOf(intakeKcal = 2300)))
        assertEquals(HomeTexts.HERO_TITLE, HomeTexts.heroTitle(notReady))
        assertEquals(HomeTexts.HERO_TITLE, HomeTexts.heroTitle(null))
        assertEquals("오늘 820킬로칼로리 더 먹을 수 있어요", HomeTexts.spoken(HomeTexts.heroTitle(calorieOf(intakeKcal = 1280))))
    }

    @Test
    fun heroSubtitleAndNumbers() {
        assertEquals("목표 2,100kcal 중 1,280kcal 먹었어요", HomeTexts.heroSubtitle(calorieOf(intakeKcal = 1280)))
        assertEquals("꾸기가 하루 목표를 계산하고 있어요", HomeTexts.heroSubtitle(notReady))
        assertEquals(HomeTexts.HERO_SUBTITLE, HomeTexts.heroSubtitle(null))
        assertEquals("12,345", HomeTexts.kcal(12345))
        assertEquals("남았어요", HomeTexts.remainingLabel(820))
        assertEquals("820", HomeTexts.remainingValue(820))
        assertEquals("더 먹었어요", HomeTexts.remainingLabel(-200))
        assertEquals("200", HomeTexts.remainingValue(-200))
        assertEquals("—", HomeTexts.remainingValue(null))
        assertEquals("목표 2,100kcal", HomeTexts.goalLabel(2100))
        assertEquals("목표 계산 중", HomeTexts.goalLabel(null))
    }

    @Test
    fun calorieProgressAndDescription() {
        assertEquals(0f, HomeTexts.calorieProgress(calorieOf(intakeKcal = 0)), 0f)
        assertEquals(1280f / 2100f, HomeTexts.calorieProgress(calorieOf(intakeKcal = 1280)), 0.0001f)
        assertEquals(1f, HomeTexts.calorieProgress(calorieOf(intakeKcal = 2500)), 0f)
        assertEquals(0f, HomeTexts.calorieProgress(notReady), 0f)

        assertEquals(
            "오늘 칼로리, 1,280킬로칼로리 먹었고 820킬로칼로리 남았어요. 목표 2,100킬로칼로리",
            HomeTexts.calorieDescription(calorieOf(intakeKcal = 1280)),
        )
        assertEquals(
            "오늘 칼로리, 2,300킬로칼로리 먹었고 목표보다 200킬로칼로리 더 먹었어요. 목표 2,100킬로칼로리",
            HomeTexts.calorieDescription(calorieOf(intakeKcal = 2300)),
        )
        assertEquals("오늘 칼로리, 300킬로칼로리 먹었어요. 하루 목표를 계산하고 있어요", HomeTexts.calorieDescription(notReady))
    }

    /** 온보딩 직후 목표가 아직 없는 날(D5) */
    private val notReady = calorieOf(intakeKcal = 300).copy(goalReady = false, targetKcal = null, remainingKcal = null)

    // E05 마지막 끼니 카드 문구
    @Test
    fun lastMealCardTexts() {
        assertEquals("3:48 남음", HomeTexts.lastMealTimeLeft(228))
        assertEquals("1:00 남음", HomeTexts.lastMealTimeLeft(60))
        assertEquals("59분 남음", HomeTexts.lastMealTimeLeft(59))
        assertEquals("3시간 48분 남음", HomeTexts.lastMealTimeLeftSpoken(228))
        assertEquals("2시간 남음", HomeTexts.lastMealTimeLeftSpoken(120))
        assertEquals("5분 남음", HomeTexts.lastMealTimeLeftSpoken(5))
        val until = Instant.parse("2026-11-14T12:12:00Z")
        assertEquals(1L, HomeTexts.lastMealMinutesLeft(until, until.minusSeconds(1)))
        assertEquals(60L, HomeTexts.lastMealMinutesLeft(until, until.minusSeconds(3600)))
        assertEquals(61L, HomeTexts.lastMealMinutesLeft(until, until.minusSeconds(3601)))
        assertEquals(0L, HomeTexts.lastMealMinutesLeft(until, until.plusSeconds(5)))
        assertEquals("연어 포케 + 삶은 달걀", HomeTexts.lastMealFoodsLine(listOf("연어 포케", "삶은 달걀")))
        assertEquals("1,560kcal · 눌러서 보기", HomeTexts.lastMealCollapsedDetail(java.math.BigDecimal("1559.5")))
        assertEquals("2개", HomeTexts.lastMealAmount(100, 2))
        assertEquals("400g", HomeTexts.lastMealAmount(400, null))
        assertEquals(
            "탄 62 · 단 30 · 지 18",
            HomeTexts.lastMealMacros(java.math.BigDecimal("62.4"), java.math.BigDecimal("30"), java.math.BigDecimal("17.5")),
        )
        assertEquals("1/3", HomeTexts.lastMealPage(1, 3))
        assertEquals("다시 추천, 0번 남음", HomeTexts.lastMealRefreshDescription(0))
        // 거두는 시각은 기기 시간대와 상관없이 한국 시간이다
        val deviceZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            assertEquals("오후 9:12까지 보여요 · 저녁을 기록하면 사라져요", HomeTexts.lastMealExpiryNote(until))
            assertEquals("오전 9:05까지 보여요 · 저녁을 기록하면 사라져요", HomeTexts.lastMealExpiryNote(Instant.parse("2026-11-14T00:05:00Z")))
        } finally {
            TimeZone.setDefault(deviceZone)
        }
        assertEquals("지난주 리포트, 새 리포트 있음", HomeTexts.reportRailDescription(unread = true))
        assertEquals("지난주 리포트", HomeTexts.reportRailDescription(unread = false))
    }

    // S15P31E101-704. 대화 입구는 단추 글자와 낭독 모두 화면 제목과 같은 "꾸기에게 묻기"다
    @Test
    fun chatEntranceUsesOneName() {
        assertEquals("꾸기에게 묻기", HomeTexts.RAIL_CHAT)
        assertEquals("꾸기에게 묻기", HomeTexts.RAIL_CHAT_DESCRIPTION)
    }

    @Test
    fun refreshActionLabel() {
        assertEquals("새로고침", HomeTexts.REFRESH_ACTION)
    }

    // S15P31E101-500. 칼로리 카드는 눌리는 노드라 요약과 이동할 곳을 한 문장으로 읽는다
    @Test
    fun calorieCardDescription() {
        assertEquals(
            "칼로리, 820 kcal 남았어요, 목표 2,100 kcal 중 1,280 kcal 섭취, 목표 칼로리 근거 보기",
            HomeTexts.calorieCardDescription(calorieOf(intakeKcal = 1280)),
        )
    }

    // S15P31E101-577 T7. 묻는 중이면 카드 설명에 안내를 넣는다
    @Test
    fun calorieCardDescriptionWithRecalcPending() {
        assertEquals(
            "칼로리, 프로필이 바뀌었어요. 목표를 다시 계산할지 골라 주세요, 820 kcal 남았어요, 목표 2,100 kcal 중 1,280 kcal 섭취, 목표 칼로리 근거 보기",
            HomeTexts.calorieCardDescription(calorieOf(intakeKcal = 1280), recalcPending = true),
        )
    }
}
