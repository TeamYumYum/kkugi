package com.nyamnyam.feature.coaching.data.model

import java.math.BigDecimal
import java.time.LocalDate

/**
 * 지난주를 요약한 주간 리포트(REQ-COACH-09). 서버 조회 응답(S15P31E101-460 D9)과 같은 모양의 화면 전용 모델이다.
 * 값은 서버가 계산한 그대로이고 폰은 다시 계산하지 않는다. 값이 없는 칸은 null이다.
 *
 * @param weekStartDate 리포트의 주(월요일)
 * @param periodStartDate 기간 시작일. 온보딩한 주는 온보딩일이다
 * @param periodEndDate 기간 마지막 날(일요일)
 */
data class WeeklyReport(
    val weekStartDate: LocalDate,
    val periodStartDate: LocalDate,
    val periodEndDate: LocalDate,
    val diet: WeeklyReportDiet,
    val nutrients: WeeklyReportNutrients,
    val workout: WeeklyReportWorkout,
    val weight: WeeklyReportWeight,
    val comment: WeeklyReportComment,
)

data class WeeklyReportDiet(
    val periodDays: Int,
    val loggedDays: Int,
    val achievedDays: Int,
    val avgIntakeKcal: Int?,
    val avgTargetKcal: Int?,
    val level: DietLevel,
)

/** 서버가 붙인 식단 라벨. 기록한 날이 없으면 [NO_RECORD]다 */
enum class DietLevel { GOOD, FAIR, LOW, NO_RECORD }

data class WeeklyReportNutrients(
    val carbRate: BigDecimal?,
    val proteinRate: BigDecimal?,
    val fatRate: BigDecimal?,
    val weakest: Nutrient?,
)

enum class Nutrient { CARB, PROTEIN, FAT }

data class WeeklyReportWorkout(
    val countedCount: Int?,
    val targetCount: Int?,
    val level: WorkoutLevel,
)

/** 그 주의 주간 운동 판정. 목표가 없던 주는 [NO_GOAL]이다 */
enum class WorkoutLevel { ACHIEVED, MISSED, NO_GOAL }

data class WeeklyReportWeight(
    val firstKg: BigDecimal?,
    val lastKg: BigDecimal?,
    val changeKg: BigDecimal?,
    val trend: WeightTrend,
)

enum class WeightTrend { DOWN, UP, FLAT, NO_RECORD }

/** 코멘트 문장. 출처(AI 또는 정해 둔 문구)와 관계없이 같은 모양으로 보여 준다(설계 결정 D6) */
data class WeeklyReportComment(
    val text: String,
    val source: CommentSource,
)

enum class CommentSource { AI, FIXED }

/** 리포트 조회 결과. 실패는 예외가 아니라 결과로 돌려준다 */
sealed interface WeeklyReportLoad {
    data class Loaded(
        val report: WeeklyReport,
    ) : WeeklyReportLoad

    /** 서버 404. 아직 리포트가 없다 */
    data object NotFound : WeeklyReportLoad

    /** 네트워크·서버 오류 */
    data object Failed : WeeklyReportLoad
}

/** 회원의 건강 목표. 체중 변화가 목표에 맞는지 고를 때만 쓴다(S15P31E101-461 화면 결정, 2026-11-03 사용자) */
enum class HealthGoal { LOSE, MAINTAIN, GAIN }
