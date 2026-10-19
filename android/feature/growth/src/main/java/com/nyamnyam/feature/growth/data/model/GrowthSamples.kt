package com.nyamnyam.feature.growth.data.model

import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY

/**
 * Growth 서버 API가 생기기 전까지 쓰는 목데이터. 값은 화면 설계(2026-10-15)의 성장 탭 예시를 따른다.
 * 미리보기와 테스트도 같은 값을 쓴다.
 */
object GrowthSamples {
    /** 식단 스트릭 7일째, 운동 스트릭 2주째. 오늘은 수요일이고, 이번 주 목표 3회 중 2회를 했다. */
    val ongoing =
        GrowthSummary(
            nickname = "지현",
            today = WEDNESDAY,
            dietStreak =
                DietStreak(
                    days = 7,
                    thisWeek = mapOf(MONDAY to DayResult.ACHIEVED, TUESDAY to DayResult.ACHIEVED),
                ),
            workoutStreak =
                WorkoutStreak(
                    weeks = 2,
                    workoutDays = setOf(MONDAY, WEDNESDAY),
                    weeklyGoal = 3,
                    doneThisWeek = 2,
                ),
        )

    /** 온보딩 직후. 식단 스트릭 0일, 운동 스트릭 0주로 시작한다(REQ-GROWTH-01). */
    val justStarted =
        GrowthSummary(
            nickname = "지현",
            today = WEDNESDAY,
            dietStreak = DietStreak(days = 0, thisWeek = emptyMap()),
            workoutStreak = WorkoutStreak(weeks = 0, workoutDays = emptySet(), weeklyGoal = 3, doneThisWeek = 0),
        )

    /** 화요일에 하루 목표를 놓쳐 식단 스트릭이 다시 시작된 주. 오늘은 목요일이다(REQ-GROWTH-07). */
    val afterMiss =
        GrowthSummary(
            nickname = "지현",
            today = THURSDAY,
            dietStreak =
                DietStreak(
                    days = 1,
                    thisWeek =
                        mapOf(
                            MONDAY to DayResult.ACHIEVED,
                            TUESDAY to DayResult.MISSED,
                            WEDNESDAY to DayResult.ACHIEVED,
                        ),
                ),
            workoutStreak =
                WorkoutStreak(
                    weeks = 0,
                    workoutDays = setOf(TUESDAY),
                    weeklyGoal = 3,
                    doneThisWeek = 1,
                ),
        )
}
