package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyReportResponse
import com.nyamnyam.core.network.generated.model.WeeklyReportResponse
import com.nyamnyam.core.network.service.WeeklyReportService
import com.nyamnyam.feature.coaching.data.model.CommentSource
import com.nyamnyam.feature.coaching.data.model.DietLevel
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
import retrofit2.Response
import java.time.LocalDate
import java.time.format.DateTimeParseException
import javax.inject.Inject
import com.nyamnyam.core.network.generated.model.WeeklyReportComment as CommentDto
import com.nyamnyam.core.network.generated.model.WeeklyReportDiet as DietDto
import com.nyamnyam.core.network.generated.model.WeeklyReportNutrients as NutrientsDto
import com.nyamnyam.core.network.generated.model.WeeklyReportWeight as WeightDto
import com.nyamnyam.core.network.generated.model.WeeklyReportWorkout as WorkoutDto

/** 서버에서 리포트를 읽는 곳. [DefaultWeeklyReportRepository]만 쓴다(플랜 S15P31E101-461 D5) */
interface WeeklyReportSource {
    suspend fun latest(): WeeklyReportLoad

    suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad
}

/**
 * `:core` 생성 DTO로 서버 리포트를 읽는다(S15P31E101-460 D9). 실패는 예외가 아니라 [WeeklyReportLoad]로 돌려준다.
 * - 404 NOT_FOUND와 400 INVALID_INPUT(월요일이 아닌 주)은 그 주 리포트가 없는 것으로 본다
 * - 그 밖의 오류, 읽지 못한 응답, 화면 모델이 모르는 enum 값은 조회 실패다
 */
class RemoteWeeklyReportSource
    @Inject
    constructor(
        private val service: WeeklyReportService,
    ) : WeeklyReportSource {
        override suspend fun latest(): WeeklyReportLoad = load { service.getLatestWeeklyReport() }

        override suspend fun ofWeek(weekStartDate: LocalDate): WeeklyReportLoad = load { service.getWeeklyReport(weekStartDate.toString()) }

        private suspend fun load(request: suspend () -> Response<ApiResponseWeeklyReportResponse>): WeeklyReportLoad =
            try {
                WeeklyReportLoad.Loaded(apiCall(request) { it.data }.toModel())
            } catch (e: ApiException) {
                if (e.code in NOT_FOUND_CODES) WeeklyReportLoad.NotFound else WeeklyReportLoad.Failed
            } catch (e: IllegalArgumentException) {
                // 계약에 enum 값이 늘었는데 화면 모델이 모르는 경우다. 앱을 끄지 않고 조회 실패로 본다(리뷰 X4)
                WeeklyReportLoad.Failed
            }

        private companion object {
            val NOT_FOUND_CODES = setOf("NOT_FOUND", "INVALID_INPUT")
        }
    }

private fun WeeklyReportResponse.toModel(): WeeklyReport =
    WeeklyReport(
        weekStartDate = weekStartDate.toLocalDate(),
        periodStartDate = periodStartDate.toLocalDate(),
        periodEndDate = periodEndDate.toLocalDate(),
        diet = diet.toModel(),
        nutrients = nutrients.toModel(),
        workout = workout.toModel(),
        weight = weight.toModel(),
        comment = comment.toModel(),
    )

private fun DietDto.toModel(): WeeklyReportDiet =
    WeeklyReportDiet(
        periodDays = periodDays,
        loggedDays = loggedDays,
        achievedDays = achievedDays,
        avgIntakeKcal = avgIntakeKcal,
        avgTargetKcal = avgTargetKcal,
        level = DietLevel.valueOf(level.value),
    )

private fun NutrientsDto.toModel(): WeeklyReportNutrients =
    WeeklyReportNutrients(
        carbRate = carbRate,
        proteinRate = proteinRate,
        fatRate = fatRate,
        weakest = weakest?.let { Nutrient.valueOf(it.value) },
    )

private fun WorkoutDto.toModel(): WeeklyReportWorkout =
    WeeklyReportWorkout(
        countedCount = countedCount,
        targetCount = targetCount,
        level = WorkoutLevel.valueOf(level.value),
    )

private fun WeightDto.toModel(): WeeklyReportWeight =
    WeeklyReportWeight(
        firstKg = firstKg,
        lastKg = lastKg,
        changeKg = changeKg,
        trend = WeightTrend.valueOf(trend.value),
    )

private fun CommentDto.toModel(): WeeklyReportComment = WeeklyReportComment(text = text, source = CommentSource.valueOf(source.value))

/** 계약의 `format: date`는 생성 DTO에서 문자열이다. 읽지 못하면 `apiCall`처럼 [ApiException.UNKNOWN]으로 바꿔 조회 실패가 된다 */
private fun String.toLocalDate(): LocalDate =
    try {
        LocalDate.parse(this)
    } catch (e: DateTimeParseException) {
        throw ApiException(status = null, code = ApiException.UNKNOWN, message = "응답을 읽지 못했다", cause = e)
    }
