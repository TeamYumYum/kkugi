package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * 주간 리포트 화면과 카드 문구. 숫자는 서버 값을 쓴다(REQ-COACH-09).
 * 영양소 달성률만 정수로 버려 보인다. 반올림하면 89.5%가 "90%"로 보여 서버의 90% 미만 판정(가장 부족한 영양소)과 어긋나기 때문이다(2026-11-03 사용자 결정, 리뷰 X2)
 */
internal object WeeklyReportTexts {
    const val TITLE = "주간 리포트"
    const val FIRST_WEEK = "첫 주"
    const val NO_RECORD = "기록 없음"
    const val DIET = "식단 · 하루 목표 달성"
    const val NUTRIENTS = "영양소 · 목표 대비"
    const val NUTRIENT_GOAL_HINT = "세로선이 목표(100%)예요."
    const val WORKOUT = "운동"
    const val WORKOUT_NO_GOAL = "목표를 정하지 않은 주예요"
    const val WEIGHT = "체중"
    const val WEIGHT_SINGLE = "한 번 기록했어요"
    const val LOADING = "리포트를 불러오는 중이에요"
    const val EMPTY = "아직 이 주의 리포트가 없어요"
    const val EMPTY_HINT = "리포트는 매주 월요일 아침에 도착해요."
    const val ERROR = "리포트를 불러오지 못했어요"
    const val ERROR_HINT = "잠시 뒤에 다시 시도해 주세요."
    const val CARD_TITLE = "지난주 리포트가 도착했어요"

    /** 이미 본 최신 리포트로 들어가는 작은 줄(플랜 S15P31E101-525 D1) */
    const val ENTRY_TITLE = "주간 리포트 보기 ›"

    /** 주차 화살표의 화면 읽기 설명(플랜 S15P31E101-525 D3) */
    const val PREVIOUS_WEEK = "이전 주 리포트"
    const val NEXT_WEEK = "다음 주 리포트"

    /** 코멘트 말풍선의 이름 */
    const val COACH_NAME = "꾸기"

    /** 리포트 끝의 할 일(S15P31E101-604 D6) */
    const val NEXT_STEPS = "이번 주도 이어가요"
    const val OPEN_TARGET = "목표 칼로리 보기"
    const val OPEN_TARGET_HINT = "이번 주 목표와 정한 이유를 확인해요"
    const val OPEN_WEIGHT = "체중 기록하기"
    const val OPEN_WEIGHT_HINT = "체중 기록은 다음 목표 조정에 쓰여요"

    /** 체중 칩의 색이 뜻하는 바를 화면 읽기에도 알린다(리뷰 X3) */
    const val WEIGHT_ON_TRACK = "목표에 맞는 변화예요"

    private val KCAL: NumberFormat = NumberFormat.getIntegerInstance(Locale.KOREA)

    fun period(
        start: LocalDate,
        end: LocalDate,
    ): String = "${date(start)} - ${date(end)}"

    /** 기간 아래 줄. 온보딩한 주는 기간이 7일보다 짧고 "첫 주"를 붙인다 */
    fun periodCaption(
        start: LocalDate,
        end: LocalDate,
        weekStart: LocalDate,
    ): String {
        val days = "${ChronoUnit.DAYS.between(start, end) + 1}일"
        return if (start != weekStart) "$days · $FIRST_WEEK" else days
    }

    fun cardCaption(weekStartDate: LocalDate): String = "${date(weekStartDate)} 주 · 열어 보기 ›"

    /** 주차 화살표 사이의 주 이름. 예: 10월 26일 주 */
    fun weekLabel(weekStartDate: LocalDate): String = "${date(weekStartDate)} 주"

    fun dietAchieved(diet: WeeklyReportDiet): String = "${diet.achievedDays} / ${diet.periodDays}일"

    fun dietIntake(diet: WeeklyReportDiet): String = "평균 섭취 ${kcal(diet.avgIntakeKcal)}"

    fun dietTarget(diet: WeeklyReportDiet): String = "목표 ${kcal(diet.avgTargetKcal)}"

    /** 서버 식단 라벨을 칩 문구로. 기록이 없으면 칩이 없다 */
    fun dietTag(level: DietLevel): String? =
        when (level) {
            DietLevel.GOOD -> "잘 지켰어요"
            DietLevel.FAIR -> "절반쯤 지켰어요"
            DietLevel.LOW -> "조금 아쉬워요"
            DietLevel.NO_RECORD -> null
        }

    /** 달성률을 정수 %로 버린다. 값이 없으면 기록 없음 */
    fun rate(value: BigDecimal?): String = value?.let { "${it.setScale(0, RoundingMode.DOWN).toPlainString()}%" } ?: NO_RECORD

    /** 세 영양소 이름은 모두 받침으로 끝나 조사는 "이"다 */
    fun weakestTag(nutrient: Nutrient): String = "${name(nutrient)}이 부족했어요"

    fun workoutCount(workout: WeeklyReportWorkout): String = "${workout.countedCount ?: 0}/${workout.targetCount ?: 0}"

    fun workoutTag(level: WorkoutLevel): String? =
        when (level) {
            WorkoutLevel.ACHIEVED -> "목표를 채웠어요"
            WorkoutLevel.MISSED -> "아쉽게 놓쳤어요"
            WorkoutLevel.NO_GOAL -> null
        }

    /** 체중 큰 숫자. 마지막 기록이고, 기록이 하나면 그 값이다 */
    fun weightValue(weight: WeeklyReportWeight): String = (weight.lastKg ?: weight.firstKg)?.let(::kgNumber).orEmpty()

    /** 체중 큰 숫자 아래 줄. 변화가 있으면 첫 기록, 기록이 하나면 그 사실을 적는다 */
    fun weightCaption(weight: WeeklyReportWeight): String =
        if (weight.changeKg != null && weight.firstKg != null) "${kg(weight.firstKg)}에서" else WEIGHT_SINGLE

    /** 체중 변화 칩. 기록이 둘 미만이면 칩이 없다 */
    fun weightTag(weight: WeeklyReportWeight): String? {
        val change = weight.changeKg?.abs()?.let(::kg)
        return when (weight.trend) {
            WeightTrend.DOWN -> "$change 줄었어요"
            WeightTrend.UP -> "$change 늘었어요"
            WeightTrend.FLAT -> "거의 그대로예요"
            WeightTrend.NO_RECORD -> null
        }
    }

    fun name(nutrient: Nutrient): String =
        when (nutrient) {
            Nutrient.CARB -> "탄수화물"
            Nutrient.PROTEIN -> "단백질"
            Nutrient.FAT -> "지방"
        }

    private fun kcal(value: Int?): String = value?.let { "${KCAL.format(it)}kcal" } ?: NO_RECORD

    private fun kg(value: BigDecimal): String = "${kgNumber(value)}kg"

    /** 서버는 체중을 소수 둘째 자리로 보관한다. 끝자리 0은 지우되 소수 한 자리는 남긴다(72.40 → 72.4, 72.00 → 72.0, 리뷰 X11) */
    fun kgNumber(value: BigDecimal): String {
        val stripped = value.stripTrailingZeros()
        return (if (stripped.scale() < 1) stripped.setScale(1) else stripped).toPlainString()
    }

    private fun date(value: LocalDate): String = "${value.monthValue}월 ${value.dayOfMonth}일"
}
