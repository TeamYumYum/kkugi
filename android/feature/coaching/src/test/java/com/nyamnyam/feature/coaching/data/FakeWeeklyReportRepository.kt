package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.CommentSource
import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import com.nyamnyam.feature.coaching.data.model.Nutrient
import com.nyamnyam.feature.coaching.data.model.WeeklyReport
import com.nyamnyam.feature.coaching.data.model.WeeklyReportComment
import com.nyamnyam.feature.coaching.data.model.WeeklyReportDiet
import com.nyamnyam.feature.coaching.data.model.WeeklyReportLoad
import com.nyamnyam.feature.coaching.data.model.WeeklyReportNutrients
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWorkout
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import kotlinx.coroutines.CompletableDeferred
import java.math.BigDecimal
import java.time.LocalDate

/** 테스트용 [WeeklyReportRepository]. 돌려줄 결과를 정하고, 열어 본 주의 기억을 메모리에 둔다 */
class FakeWeeklyReportRepository(
    var latestResult: WeeklyReportLoad = WeeklyReportLoad.NotFound,
    var weekResult: WeeklyReportLoad = WeeklyReportLoad.NotFound,
    var lastOpened: LocalDate? = null,
    var goal: HealthGoal? = null,
) : WeeklyReportRepository {
    val requestedWeeks = mutableListOf<LocalDate>()

    /** 주마다 다른 결과를 줄 때 쓴다. 없는 주는 [weekResult]다(플랜 S15P31E101-525) */
    val weekResults = mutableMapOf<LocalDate, WeeklyReportLoad>()

    override suspend fun latest(): WeeklyReportLoad = latestResult

    override suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad {
        requestedWeeks += weekStartDate
        return weekResults[weekStartDate] ?: weekResult
    }

    override suspend fun lastOpenedWeek(): LocalDate? = lastOpened

    /** 있으면 건강 목표 응답을 이 값이 완료될 때까지 늦춘다(리뷰 X5) */
    var goalGate: CompletableDeferred<Unit>? = null

    override suspend fun healthGoal(): HealthGoal? {
        goalGate?.await()
        return goal
    }

    /** 실제 저장소와 같이 기억한 주보다 늦은 주만 기억한다(리뷰 W1) */
    override suspend fun rememberOpened(weekStartDate: LocalDate) {
        val remembered = lastOpened
        if (remembered == null || weekStartDate.isAfter(remembered)) lastOpened = weekStartDate
    }

    companion object {
        val WEEK: LocalDate = LocalDate.of(2026, 11, 9)

        /** 모든 섹션이 채워진 리포트 */
        fun report(
            week: LocalDate = WEEK,
            periodStart: LocalDate = week,
        ) = WeeklyReport(
            weekStartDate = week,
            periodStartDate = periodStart,
            periodEndDate = week.plusDays(6),
            diet = WeeklyReportDiet(7, 5, 4, 1820, 1900, DietLevel.FAIR),
            nutrients = WeeklyReportNutrients(BigDecimal("104.0"), BigDecimal("72.0"), BigDecimal("95.0"), Nutrient.PROTEIN),
            workout = WeeklyReportWorkout(3, 4, WorkoutLevel.MISSED),
            weight = WeeklyReportWeight(BigDecimal("72.4"), BigDecimal("71.9"), BigDecimal("-0.5"), WeightTrend.DOWN),
            comment = WeeklyReportComment("이번 주에도 식단을 꾸준히 기록했어요.", CommentSource.AI),
        )
    }
}
