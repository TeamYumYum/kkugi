package com.nyamnyam.feature.growth.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseCoachingPlanResponse
import com.nyamnyam.core.network.generated.model.ApiResponseDailySummaryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseExercisePageResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLastMealRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseLatestWeightResponse
import com.nyamnyam.core.network.generated.model.ApiResponsePersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutGoalResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyWorkoutHistoryResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWeightRecordResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutSessionUploadResponse
import com.nyamnyam.core.network.generated.model.RecalcChoiceRequest
import com.nyamnyam.core.network.generated.model.RoutineSaveRequest
import com.nyamnyam.core.network.generated.model.TargetChangeRequest
import com.nyamnyam.core.network.generated.model.WeeklyWorkoutGoalPutRequest
import com.nyamnyam.core.network.generated.model.WeightRecordPutRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleCreateRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleMoveRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/**
 * 성장 탭의 운동 표시를 만드는 두 곁가지 조회의 대역(S15P31E101-404). 응답은 계약 JSON을 [NetworkJson]으로 읽어 만들어,
 * 계약에 없는 값을 쓰면 테스트가 읽는 단계에서 실패하게 한다.
 *
 * 성장 탭이 부르지 않는 메서드는 [error]로 둔다. 실수로 부르면 테스트가 그 자리에서 깨지는 편이, 빈 응답을 돌려주어
 * 조용히 지나가는 것보다 낫기 때문이다.
 */
class FakeWorkoutHistoryCoachingService(
    private val respond: suspend () -> Response<ApiResponseWeeklyWorkoutHistoryResponse>,
) : CoachingServiceStub() {
    var calls = 0
        private set

    override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> {
        calls++
        return respond()
    }
}

/** 기간 안의 완료 기록을 돌려주는 대역 */
class FakeSessionWorkoutService(
    private val respond: suspend () -> Response<ApiResponseWorkoutRecordListResponse>,
) : WorkoutServiceStub() {
    var calls = 0
        private set
    var lastRange: Pair<String, String>? = null
        private set

    override suspend fun listSessions(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutRecordListResponse> {
        calls++
        lastRange = from to to
        return respond()
    }
}

/** 성장 탭이 쓰는 메서드만 열어 두는 밑바탕. 나머지는 부르면 깨진다 */
abstract class CoachingServiceStub : com.nyamnyam.core.network.service.CoachingService {
    override suspend fun getWeeklyWorkoutHistory(): Response<ApiResponseWeeklyWorkoutHistoryResponse> = error("성장은 부르지 않는다")

    override suspend fun getCoachingPlan(): Response<ApiResponseCoachingPlanResponse> = error("성장은 부르지 않는다")

    override suspend fun changeCoachingPlanTarget(body: TargetChangeRequest): Response<ApiResponseCoachingPlanResponse> =
        error("성장은 부르지 않는다")

    override suspend fun chooseCoachingPlanRecalc(body: RecalcChoiceRequest): Response<ApiResponseVoid> = error("성장은 부르지 않는다")

    override suspend fun dailySummary(date: String): Response<ApiResponseDailySummaryResponse> = error("성장은 부르지 않는다")

    override suspend fun getLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> = error("성장은 부르지 않는다")

    override suspend fun refreshLastMealRecommendation(date: String): Response<ApiResponseLastMealRecommendationResponse> =
        error("성장은 부르지 않는다")

    override suspend fun putWeightRecord(
        recordedOn: String,
        body: WeightRecordPutRequest,
    ): Response<ApiResponseWeightRecordResponse> = error("성장은 부르지 않는다")

    override suspend fun getLatestWeightRecord(): Response<ApiResponseLatestWeightResponse> = error("성장은 부르지 않는다")

    override suspend fun listWeightRecords(
        from: String,
        to: String,
    ): Response<ApiResponseWeightRecordListResponse> = error("성장은 부르지 않는다")

    override suspend fun getWeeklyWorkoutGoal(): Response<ApiResponseWeeklyWorkoutGoalResponse> = error("성장은 부르지 않는다")

    override suspend fun putWeeklyWorkoutGoal(body: WeeklyWorkoutGoalPutRequest): Response<ApiResponseWeeklyWorkoutGoalResponse> =
        error("성장은 부르지 않는다")
}

/** 성장 탭이 쓰는 메서드만 열어 두는 밑바탕. 나머지는 부르면 깨진다 */
abstract class WorkoutServiceStub : com.nyamnyam.core.network.service.WorkoutService {
    override suspend fun getPersonalRecords(exerciseId: Long): retrofit2.Response<ApiResponsePersonalRecordListResponse> =
        error("사용하지 않는 조회")

    override suspend fun listSessions(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutRecordListResponse> = error("성장은 부르지 않는다")

    override suspend fun search(
        page: Int,
        size: Int,
    ): Response<ApiResponseExercisePageResponse> = error("성장은 부르지 않는다")

    override suspend fun listRoutines(): Response<ApiResponseRoutineListResponse> = error("성장은 부르지 않는다")

    override suspend fun getRoutine(routineId: Long): Response<ApiResponseRoutineResponse> = error("성장은 부르지 않는다")

    override suspend fun createRoutine(body: RoutineSaveRequest): Response<ApiResponseRoutineResponse> = error("성장은 부르지 않는다")

    override suspend fun replaceRoutine(
        routineId: Long,
        body: RoutineSaveRequest,
    ): Response<ApiResponseRoutineResponse> = error("성장은 부르지 않는다")

    override suspend fun deleteRoutine(routineId: Long): Response<ApiResponseVoid> = error("성장은 부르지 않는다")

    override suspend fun uploadSession(body: WorkoutSessionUploadRequest): Response<ApiResponseWorkoutSessionUploadResponse> =
        error("성장은 부르지 않는다")

    override suspend fun getSession(sessionId: Long): Response<ApiResponseWorkoutRecordDetailResponse> = error("성장은 부르지 않는다")

    override suspend fun listSchedules(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutScheduleListResponse> = error("성장은 부르지 않는다")

    override suspend fun createSchedule(body: WorkoutScheduleCreateRequest): Response<ApiResponseWorkoutScheduleResponse> =
        error("성장은 부르지 않는다")

    override suspend fun moveSchedule(
        scheduleId: Long,
        body: WorkoutScheduleMoveRequest,
    ): Response<ApiResponseWorkoutScheduleResponse> = error("성장은 부르지 않는다")

    override suspend fun deleteSchedule(scheduleId: Long): Response<ApiResponseVoid> = error("성장은 부르지 않는다")

    override suspend fun previewRoutineRecommendation(
        timesPerWeek: Int,
        style: String,
    ): Response<com.nyamnyam.core.network.generated.model.ApiResponseRoutineRecommendationResponse> = error("성장은 부르지 않는다")

    override suspend fun saveRecommendedRoutines(
        body: com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest,
    ): Response<ApiResponseRoutineListResponse> = error("성장은 부르지 않는다")
}

/** 계약 JSON으로 성공 응답을 만든다 */
internal inline fun <reified T> success(json: String): Response<T> = Response.success(NetworkJson.decodeFromString<T>(json))

/** 서버 오류 응답을 만든다 */
internal fun <T> failure(
    status: Int,
    code: String,
): Response<T> =
    Response.error(
        status,
        """{"success":false,"data":null,"error":{"code":"$code","message":"실패"}}"""
            .toResponseBody("application/json".toMediaType()),
    )
