package com.nyamnyam.feature.growth.data.model

import java.time.LocalDate

/**
 * Growth 서버 연결 전까지 쓰는 목데이터. 값은 화면 설계(2026-10-15)의 성장 탭 예시를 따르고, 모양은 성장 조회 API와 같다.
 * 미리보기와 테스트도 같은 값을 쓴다. 날짜는 2026년 10월이고 10/19가 월요일이다.
 */
object GrowthSamples {
    private val MONDAY = LocalDate.of(2026, 10, 19)
    private val TUESDAY = LocalDate.of(2026, 10, 20)
    private val WEDNESDAY = LocalDate.of(2026, 10, 21)
    private val THURSDAY = LocalDate.of(2026, 10, 22)

    /** 식단 스트릭 7일째, 운동 스트릭 2주째. 오늘은 수요일이다. */
    val ongoing =
        GrowthSummary(
            started = true,
            today = WEDNESDAY,
            dietStreak =
                DietStreak(
                    days = 7,
                    longestDays = 7,
                    thisWeek = mapOf(MONDAY to DayResult.ACHIEVED, TUESDAY to DayResult.ACHIEVED),
                ),
            workoutStreak = WorkoutStreak(weeks = 2, longestWeeks = 2),
        )

    /** 온보딩 직후. 식단 스트릭 0일, 운동 스트릭 0주로 시작한다(REQ-GROWTH-01). */
    val justStarted =
        GrowthSummary(
            started = true,
            today = WEDNESDAY,
            dietStreak = DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()),
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0),
        )

    /** 화요일에 하루 목표를 놓쳐 식단 스트릭이 다시 시작된 주. 오늘은 목요일이다(REQ-GROWTH-07). */
    val afterMiss =
        GrowthSummary(
            started = true,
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
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 2),
        )

    /** 꾸기를 받기 전(서버 `started: false`). 화면은 [justStarted]와 같게 그린다(플랜 S15P31E101-148 D3). */
    val notStarted =
        GrowthSummary(
            started = false,
            today = WEDNESDAY,
            dietStreak = DietStreak(days = 0, longestDays = 0, thisWeek = emptyMap()),
            workoutStreak = WorkoutStreak(weeks = 0, longestWeeks = 0),
        )
}
