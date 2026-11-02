package com.nyamnyam.feature.home.ui.widget

import java.text.NumberFormat
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 위젯 문구. 모두 해요체 한국어다(REQ-NF-07, docs/design-system.md 6.5). 화면 낭독 문구도 여기서 만들어 단위 테스트한다.
 * 스트릭 0의 문구는 앱 홈(`HomeTexts`)과 같다.
 */
internal object HomeWidgetTexts {
    const val REMAINING_LABEL = "남은 칼로리"
    const val OVER_LABEL = "더 먹었어요"
    const val CALORIE_LABEL = "오늘 칼로리"
    const val CALCULATING = "목표 계산 중"
    const val CALORIE_UNAVAILABLE = "연결되면 불러올게요"
    const val KCAL = "kcal"
    const val MEAL_CAPTURE = "식사 찍기"
    const val DIET_STREAK_LABEL = "식단 스트릭"
    const val WORKOUT_LABEL = "운동"
    const val WORKOUT_STREAK_LABEL = "운동 스트릭"

    const val SIGNED_OUT = "로그인하고 오늘 기록을 확인해요"
    const val SIGNED_OUT_SUB = "누르면 로그인 화면이 열려요"
    const val NEEDS_ONBOARDING = "목표를 정하면 여기에 보여요"
    const val NEEDS_ONBOARDING_SUB = "누르면 온보딩을 이어 해요"
    const val NO_DATA = "연결되면 오늘 기록을 보여 드려요"
    const val NO_DATA_SUB = "인터넷 연결이 없어요"

    private val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun kcal(value: Int): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(value)

    /** 오래된 값의 기준 시각. 예: "12:40 기준" */
    fun staleLabel(time: LocalTime): String = "${time.format(TIME)} 기준"

    fun dietStreak(days: Int): String = if (days == 0) "오늘 시작" else "${days}일째"

    fun workoutStreak(weeks: Int): String = if (weeks == 0) "이번 주 시작" else "${weeks}주째"

    /** 2×2의 스트릭 한 줄. 예: "식단 5일 · 운동 2주" */
    fun streakLine(
        dietDays: Int,
        workoutWeeks: Int,
    ): String = "식단 ${dietStreak(dietDays)} · 운동 ${workoutStreak(workoutWeeks)}"

    /** 칼로리 칸 이름. 목표를 넘으면 "더 먹었어요", 값이 없으면 "오늘 칼로리"다 */
    fun calorieLabel(calorie: CalorieView): String =
        when (calorie) {
            is CalorieView.Remaining -> REMAINING_LABEL
            is CalorieView.Over -> OVER_LABEL
            CalorieView.Calculating, CalorieView.Unavailable -> CALORIE_LABEL
        }

    /** 위젯 전체의 낭독 문구 */
    fun description(state: HomeWidgetState): String =
        when (state) {
            HomeWidgetState.SignedOut -> "꾸기 위젯, $SIGNED_OUT"
            HomeWidgetState.NeedsOnboarding -> "꾸기 위젯, $NEEDS_ONBOARDING"
            HomeWidgetState.NoData -> "꾸기 위젯, $NO_DATA"
            is HomeWidgetState.Content -> {
                val calorie =
                    when (val view = state.calorie) {
                        is CalorieView.Remaining -> "${kcal(view.kcal)}킬로칼로리 남았어요"
                        is CalorieView.Over -> "${kcal(view.kcal)}킬로칼로리 더 먹었어요"
                        CalorieView.Calculating -> CALCULATING
                        CalorieView.Unavailable -> "오늘 칼로리는 $CALORIE_UNAVAILABLE"
                    }
                val streaks = "식단 스트릭 ${dietStreak(state.dietDays)}, 운동 스트릭 ${workoutStreak(state.workoutWeeks)}"
                val stale = state.staleAt?.let { ", ${staleLabel(it)}" }.orEmpty()
                "꾸기 위젯, $calorie, $streaks$stale"
            }
        }
}
