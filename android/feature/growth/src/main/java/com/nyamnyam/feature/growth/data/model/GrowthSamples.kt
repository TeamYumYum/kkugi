package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * 미리보기와 테스트가 쓰는 목데이터. 값은 화면 설계(2026-10-15)의 성장 탭 예시를 따르고, 모양은 성장 조회 API와 같다.
 * 날짜는 2026년 10월이고 10/19가 월요일이다.
 */
object GrowthSamples {
    private val SEPTEMBER_28 = LocalDate.of(2026, 9, 28)
    private val LAST_MONDAY = LocalDate.of(2026, 10, 12)
    private val MONDAY = LocalDate.of(2026, 10, 19)
    private val TUESDAY = LocalDate.of(2026, 10, 20)
    private val WEDNESDAY = LocalDate.of(2026, 10, 21)
    private val THURSDAY = LocalDate.of(2026, 10, 22)

    /** Flyway 시드(`R__growth_badge_seed.sql`)와 같은 식단 마일스톤 뱃지 4종. 받은 날짜만 예시마다 다르다. */
    private val DIET_MILESTONES = listOf(3, 7, 30, 100)

    private fun badges(earnedOn: Map<Int, LocalDate> = emptyMap()): List<GrowthBadge> =
        DIET_MILESTONES.map { days ->
            GrowthBadge(
                code = "DIET_STREAK_${days}_DAYS",
                name = "식단 ${days}일",
                description = "식단 목표를 ${days}일 연속 달성했어요",
                category = "DIET",
                conditionKind = "STREAK_DAYS",
                threshold = days,
                earnedOn = earnedOn[days],
            )
        }

    /** [from]부터 [to]까지 하루씩 판정을 채운 길. 판정이 없는 날은 [missing]에 넣는다. */
    private fun path(
        from: LocalDate,
        to: LocalDate,
        missed: Set<LocalDate> = emptySet(),
        missing: Set<LocalDate> = emptySet(),
    ): GrowthPath =
        GrowthPath(
            from = from,
            to = to,
            days =
                generateSequence(from) { it.plusDays(1) }
                    .takeWhile { it <= to }
                    .filterNot { it in missing }
                    .associateWith { if (it in missed) DayResult.MISSED else DayResult.ACHIEVED },
        )

    /** 식단 스트릭 7일째, 운동 스트릭 2주째. 오늘은 수요일이다. */
    val ongoing =
        GrowthSummary(
            started = true,
            startedOn = SEPTEMBER_28,
            today = WEDNESDAY,
            dietStreak =
                DietStreak(
                    days = 7,
                    longestDays = 7,
                    thisWeek = mapOf(MONDAY to DayResult.ACHIEVED, TUESDAY to DayResult.ACHIEVED),
                ),
            workoutStreak = WorkoutStreak(weeks = 2, longestWeeks = 2, lastJudgedWeekStart = LAST_MONDAY),
            badges =
                badges(
                    mapOf(
                        3 to WEDNESDAY.minusDays(4),
                        7 to WEDNESDAY,
                    ),
                ),
            path = path(from = SEPTEMBER_28, to = WEDNESDAY.minusDays(1), missing = setOf(SEPTEMBER_28)),
            workoutDates = setOf(MONDAY),
        )

    /** 온보딩 직후. 식단 스트릭 0일, 운동 스트릭 0주로 시작한다(REQ-GROWTH-01). */
    val justStarted =
        GrowthSummary(
            started = true,
            startedOn = WEDNESDAY,
            today = WEDNESDAY,
            dietStreak = DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()),
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = null),
            badges = badges(),
            path = GrowthPath(from = WEDNESDAY, to = WEDNESDAY, days = emptyMap()),
        )

    /** 화요일에 하루 목표를 놓쳐 식단 스트릭이 다시 시작된 주. 오늘은 목요일이다(REQ-GROWTH-07). */
    val afterMiss =
        GrowthSummary(
            started = true,
            startedOn = SEPTEMBER_28,
            today = THURSDAY,
            dietStreak =
                DietStreak(
                    days = 1,
                    longestDays = 5,
                    thisWeek =
                        mapOf(
                            MONDAY to DayResult.ACHIEVED,
                            TUESDAY to DayResult.MISSED,
                            WEDNESDAY to DayResult.ACHIEVED,
                        ),
                ),
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 2, lastJudgedWeekStart = LAST_MONDAY),
            badges = badges(mapOf(3 to SEPTEMBER_28.plusDays(2))),
            path = path(from = SEPTEMBER_28, to = WEDNESDAY, missed = setOf(TUESDAY)),
        )

    /** 수요일에 이번 주 운동 목표를 채워 운동 스트릭이 바로 3주째가 된 주. 오늘은 목요일이다(REQ-GROWTH-13). */
    val workoutAchievedThisWeek =
        ongoing.copy(
            today = THURSDAY,
            dietStreak =
                ongoing.dietStreak.copy(
                    days = 8,
                    longestDays = 8,
                    thisWeek =
                        ongoing.dietStreak.thisWeek + (WEDNESDAY to DayResult.ACHIEVED),
                ),
            workoutStreak = WorkoutStreak(weeks = 3, longestWeeks = 3, lastJudgedWeekStart = MONDAY),
            path = path(from = SEPTEMBER_28, to = WEDNESDAY, missing = setOf(SEPTEMBER_28)),
            workoutDates = setOf(MONDAY, WEDNESDAY),
            weeklyGoalDates = setOf(WEDNESDAY),
        )

    /** 꾸기를 받기 전(서버 `started: false`). 화면은 [justStarted]와 같게 그린다(플랜 S15P31E101-148 D3). */
    val notStarted =
        GrowthSummary(
            started = false,
            startedOn = null,
            today = WEDNESDAY,
            dietStreak = DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()),
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0, lastJudgedWeekStart = null),
            badges = badges(),
            path = GrowthPath.EMPTY,
        )
}
