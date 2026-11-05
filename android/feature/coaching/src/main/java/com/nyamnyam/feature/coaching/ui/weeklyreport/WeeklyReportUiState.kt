package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.WeeklyReport
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import java.time.LocalDate

/** 리포트 화면 상태(플랜 S15P31E101-461 T1-T3) */
sealed interface WeeklyReportUiState {
    data object Loading : WeeklyReportUiState

    data class Loaded(
        val report: WeeklyReportContent,
    ) : WeeklyReportUiState

    /** 그 주 리포트가 없다(서버 404 또는 잘못된 주) */
    data object Empty : WeeklyReportUiState

    /** 불러오지 못했다. 다시 시도할 수 있다 */
    data object Error : WeeklyReportUiState
}

/** 섹션 하나. 서버 값이 비어 있으면 [NoRecord]로 "기록 없음"을 보여 준다(설계 결정 D6) */
sealed interface ReportSection<out T> {
    data class Shown<T>(
        val value: T,
    ) : ReportSection<T>

    data object NoRecord : ReportSection<Nothing>
}

data class WeeklyReportContent(
    val weekStartDate: LocalDate,
    val periodStartDate: LocalDate,
    val periodEndDate: LocalDate,
    val diet: ReportSection<WeeklyReportDiet>,
    val nutrients: ReportSection<WeeklyReportNutrients>,
    val workout: ReportSection<WeeklyReportWorkout>,
    val weight: ReportSection<WeeklyReportWeight>,
    val comment: String,
    /** 체중 변화가 건강 목표에 맞는가. 맞으면 체중 칩을 성공 색으로 칠한다. 목표를 모르면 거짓이다 */
    val weightOnTrack: Boolean = false,
)

/**
 * 서버 리포트를 화면 섹션으로 나눈다. 다음 경우에 그 섹션은 기록 없음이다.
 * - 식단: 식사를 기록한 날이 없다(`NO_RECORD`)
 * - 영양소: 세 달성률이 모두 없다
 * - 운동: 그 주 목표가 없다(`NO_GOAL`)
 * - 체중: 그 주 체중 기록이 없다
 *
 * [healthGoal]이 있으면 체중 변화가 목표에 맞는지 정한다. 감량은 DOWN, 증량은 UP, 유지는 FLAT이 맞는 변화다.
 */
internal fun WeeklyReport.toContent(healthGoal: HealthGoal? = null): WeeklyReportContent =
    WeeklyReportContent(
        weekStartDate = weekStartDate,
        periodStartDate = periodStartDate,
        periodEndDate = periodEndDate,
        diet = if (diet.level == DietLevel.NO_RECORD) ReportSection.NoRecord else ReportSection.Shown(diet),
        nutrients =
            if (nutrients.carbRate == null && nutrients.proteinRate == null && nutrients.fatRate == null) {
                ReportSection.NoRecord
            } else {
                ReportSection.Shown(nutrients)
            },
        workout = if (workout.level == WorkoutLevel.NO_GOAL) ReportSection.NoRecord else ReportSection.Shown(workout),
        weight = if (weight.firstKg == null) ReportSection.NoRecord else ReportSection.Shown(weight),
        comment = comment.text,
        weightOnTrack = weightOnTrack(weight.trend, healthGoal),
    )

internal fun weightOnTrack(
    trend: WeightTrend,
    healthGoal: HealthGoal?,
): Boolean =
    when (healthGoal) {
        HealthGoal.LOSE -> trend == WeightTrend.DOWN
        HealthGoal.GAIN -> trend == WeightTrend.UP
        HealthGoal.MAINTAIN -> trend == WeightTrend.FLAT
        null -> false
    }
