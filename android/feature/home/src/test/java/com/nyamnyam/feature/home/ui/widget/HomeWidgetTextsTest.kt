package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.workout.TodayWorkout
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** 위젯 문구와 낭독 문구(플랜 S15P31E101-448 T10). 모두 해요체다 */
class HomeWidgetTextsTest {
    @Test
    fun labelsAndValues() {
        assertEquals("1,350", HomeWidgetTexts.kcal(1350))
        assertEquals("12:40 기준", HomeWidgetTexts.staleLabel(LocalTime.of(12, 40)))
        assertEquals("09:05 기준", HomeWidgetTexts.staleLabel(LocalTime.of(9, 5)))
        assertEquals("5일째", HomeWidgetTexts.dietStreak(5))
        assertEquals("오늘 시작", HomeWidgetTexts.dietStreak(0))
        assertEquals("2주째", HomeWidgetTexts.workoutStreak(2))
        assertEquals("이번 주 시작", HomeWidgetTexts.workoutStreak(0))
        assertEquals("식단 5일째 · 운동 2주째", HomeWidgetTexts.streakLine(5, 2))
        assertEquals("식단 오늘 시작 · 운동 이번 주 시작", HomeWidgetTexts.streakLine(0, 0))
        assertEquals("남은 칼로리", HomeWidgetTexts.calorieLabel(CalorieView.Remaining(800, 0.6f)))
        assertEquals("더 먹었어요", HomeWidgetTexts.calorieLabel(CalorieView.Over(300)))
        assertEquals("오늘 칼로리", HomeWidgetTexts.calorieLabel(CalorieView.Calculating))
        assertEquals("오늘 칼로리", HomeWidgetTexts.calorieLabel(CalorieView.Unavailable))
    }

    @Test
    fun descriptions() {
        assertEquals(
            "꾸기 위젯, 800킬로칼로리 남았어요, 식단 스트릭 5일째, 운동 스트릭 2주째",
            HomeWidgetTexts.description(HomeWidgetState.Content(CalorieView.Remaining(800, 0.6f), 5, 2, staleAt = null)),
        )
        assertEquals(
            "꾸기 위젯, 300킬로칼로리 더 먹었어요, 식단 스트릭 5일째, 운동 스트릭 2주째",
            HomeWidgetTexts.description(HomeWidgetState.Content(CalorieView.Over(300), 5, 2, staleAt = null)),
        )
        assertEquals(
            "꾸기 위젯, 1,350킬로칼로리 남았어요, 식단 스트릭 5일째, 운동 스트릭 2주째, 12:40 기준",
            HomeWidgetTexts.description(HomeWidgetState.Content(CalorieView.Remaining(1350, 0.3f), 5, 2, staleAt = LocalTime.of(12, 40))),
        )
        assertEquals(
            "꾸기 위젯, 오늘 칼로리는 연결되면 불러올게요, 식단 스트릭 5일째, 운동 스트릭 2주째, 21:30 기준",
            HomeWidgetTexts.description(HomeWidgetState.Content(CalorieView.Unavailable, 5, 2, staleAt = LocalTime.of(21, 30))),
        )
        assertEquals(
            "꾸기 위젯, 목표 계산 중, 식단 스트릭 오늘 시작, 운동 스트릭 이번 주 시작",
            HomeWidgetTexts.description(HomeWidgetState.Content(CalorieView.Calculating, 0, 0, staleAt = null)),
        )
        assertEquals("꾸기 위젯, 로그인하고 오늘 기록을 확인해요", HomeWidgetTexts.description(HomeWidgetState.SignedOut))
        assertEquals("꾸기 위젯, 목표를 정하면 여기에 보여요", HomeWidgetTexts.description(HomeWidgetState.NeedsOnboarding))
        assertEquals("꾸기 위젯, 연결되면 오늘 기록을 보여 드려요", HomeWidgetTexts.description(HomeWidgetState.NoData))
    }

    /** T10: 운동 칸 문구(플랜 S15P31E101-449 D2·D6). 이름이 없으면 자유 운동이나 루틴으로 보인다 */
    @Test
    fun workoutTexts() {
        val inProgress = TodayWorkout.InProgress("가슴", 3, 12)
        assertEquals("운동 중", HomeWidgetTexts.workoutLabel(inProgress))
        assertEquals("오늘 운동", HomeWidgetTexts.workoutLabel(TodayWorkout.None))
        assertEquals("가슴", HomeWidgetTexts.workoutTitle(inProgress))
        assertEquals("자유 운동", HomeWidgetTexts.workoutTitle(TodayWorkout.InProgress(null, 0, 4)))
        assertEquals("하체", HomeWidgetTexts.workoutTitle(TodayWorkout.Planned("하체")))
        assertEquals("루틴", HomeWidgetTexts.workoutTitle(TodayWorkout.Planned(null)))
        assertEquals("루틴", HomeWidgetTexts.workoutTitle(TodayWorkout.Done(null)))
        assertEquals("오늘 일정 없음", HomeWidgetTexts.workoutTitle(TodayWorkout.None))
        assertEquals("세트 3/12", HomeWidgetTexts.setProgress(3, 12))
        assertEquals("운동 스트릭 2주째", HomeWidgetTexts.workoutStreakLine(2))
        assertEquals("운동 중 가슴, 세트 12개 중 3개 완료", HomeWidgetTexts.workoutDescription(inProgress))
        assertEquals("오늘 운동 하체", HomeWidgetTexts.workoutDescription(TodayWorkout.Planned("하체")))
        assertEquals("오늘 운동 하체 완료했어요", HomeWidgetTexts.workoutDescription(TodayWorkout.Done("하체")))
        assertEquals("오늘 운동 오늘 일정 없음", HomeWidgetTexts.workoutDescription(TodayWorkout.None))
        assertEquals(
            "꾸기 위젯, 800킬로칼로리 남았어요, 운동 중 가슴, 세트 12개 중 3개 완료, 식단 스트릭 5일째, 운동 스트릭 2주째",
            HomeWidgetTexts.description(
                HomeWidgetState.Content(CalorieView.Remaining(800, 0.6f), 5, 2, staleAt = null, workout = inProgress),
            ),
        )
    }
}
