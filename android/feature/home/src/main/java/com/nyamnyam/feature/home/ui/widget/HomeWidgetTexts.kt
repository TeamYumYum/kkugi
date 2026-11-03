package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.workout.TodayWorkout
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
    const val WORKOUT_IN_PROGRESS_LABEL = "운동 중"
    const val TODAY_WORKOUT_LABEL = "오늘 운동"
    const val FREE_WORKOUT = "자유 운동"
    const val UNNAMED_ROUTINE = "루틴"
    const val NO_WORKOUT_TODAY = "오늘 일정 없음"
    const val WORKOUT_DONE = "완료했어요"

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

    /** 운동 칸 이름(S15P31E101-449 D6). 진행 중이면 "운동 중", 아니면 "오늘 운동"이다 */
    fun workoutLabel(workout: TodayWorkout): String =
        if (workout is TodayWorkout.InProgress) WORKOUT_IN_PROGRESS_LABEL else TODAY_WORKOUT_LABEL

    /** 운동 칸의 큰 줄. 진행 중 운동 이름이나 오늘 루틴 이름이다. 이름이 없으면 "자유 운동"이나 "루틴"이다 */
    fun workoutTitle(workout: TodayWorkout): String =
        when (workout) {
            is TodayWorkout.InProgress -> workout.name ?: FREE_WORKOUT
            is TodayWorkout.Planned -> workout.routineName ?: UNNAMED_ROUTINE
            is TodayWorkout.Done -> workout.routineName ?: UNNAMED_ROUTINE
            TodayWorkout.None -> NO_WORKOUT_TODAY
        }

    /** 진행 중 운동의 세트 진행. 예: "세트 3/12" */
    fun setProgress(
        completed: Int,
        planned: Int,
    ): String = "세트 $completed/$planned"

    /** 운동 칸 아랫줄의 스트릭. 예: "운동 스트릭 2주째" */
    fun workoutStreakLine(weeks: Int): String = "$WORKOUT_STREAK_LABEL ${workoutStreak(weeks)}"

    /** 운동 칸의 낭독 문구 */
    fun workoutDescription(workout: TodayWorkout): String =
        when (workout) {
            is TodayWorkout.InProgress ->
                "$WORKOUT_IN_PROGRESS_LABEL ${workoutTitle(workout)}, 세트 ${workout.plannedSets}개 중 ${workout.completedSets}개 완료"
            is TodayWorkout.Planned -> "$TODAY_WORKOUT_LABEL ${workoutTitle(workout)}"
            is TodayWorkout.Done -> "$TODAY_WORKOUT_LABEL ${workoutTitle(workout)} $WORKOUT_DONE"
            TodayWorkout.None -> "$TODAY_WORKOUT_LABEL $NO_WORKOUT_TODAY"
        }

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
                val workout = state.workout?.let { ", ${workoutDescription(it)}" }.orEmpty()
                val stale = state.staleAt?.let { ", ${staleLabel(it)}" }.orEmpty()
                "꾸기 위젯, $calorie$workout, $streaks$stale"
            }
        }
}
