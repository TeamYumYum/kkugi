package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseExercisePageResponse
import com.nyamnyam.core.network.generated.model.ApiResponsePersonalRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineRecommendationResponse
import com.nyamnyam.core.network.generated.model.ApiResponseRoutineResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleListResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutScheduleResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutSessionUploadResponse
import com.nyamnyam.core.network.generated.model.RoutineRecommendationSaveRequest
import com.nyamnyam.core.network.generated.model.RoutineSaveRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleCreateRequest
import com.nyamnyam.core.network.generated.model.WorkoutScheduleMoveRequest
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.service.WorkoutService
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.Response

/**
 * 루틴 API 대역. 응답은 JSON 문자열을 [NetworkJson]으로 읽어 만든다(계약에 없는 값은 읽을 때 실패한다).
 * 보낸 요청 본문을 기록해 PUT·POST 본문의 ID·목표 매핑을 검사한다.
 */
class FakeRoutineWorkoutService : WorkoutService {
    /** 목록 응답을 만드는 함수. 기본은 빈 목록 */
    var list: suspend () -> Response<ApiResponseRoutineListResponse> = { routineList(emptyList()) }
    var create: suspend (RoutineSaveRequest) -> Response<ApiResponseRoutineResponse> = { error("create 응답 미설정") }
    var replace: suspend (Long, RoutineSaveRequest) -> Response<ApiResponseRoutineResponse> = { _, _ -> error("replace 응답 미설정") }
    var delete: suspend (Long) -> Response<ApiResponseVoid> = { error("delete 응답 미설정") }

    val listCalls = mutableListOf<Unit>()
    val createBodies = mutableListOf<RoutineSaveRequest>()
    val replaceBodies = mutableListOf<Pair<Long, RoutineSaveRequest>>()
    val deleteIds = mutableListOf<Long>()

    override suspend fun getPersonalRecords(exerciseId: Long): retrofit2.Response<ApiResponsePersonalRecordListResponse> =
        error("사용하지 않는 조회")

    override suspend fun search(
        page: Int,
        size: Int,
    ): Response<ApiResponseExercisePageResponse> = error("이 대역은 카탈로그를 다루지 않는다")

    override suspend fun listRoutines(): Response<ApiResponseRoutineListResponse> {
        listCalls += Unit
        return list()
    }

    override suspend fun getRoutine(routineId: Long): Response<ApiResponseRoutineResponse> = error("폰은 상세를 서버에서 읽지 않는다")

    override suspend fun createRoutine(body: RoutineSaveRequest): Response<ApiResponseRoutineResponse> {
        createBodies += body
        return create(body)
    }

    override suspend fun replaceRoutine(
        routineId: Long,
        body: RoutineSaveRequest,
    ): Response<ApiResponseRoutineResponse> {
        replaceBodies += routineId to body
        return replace(routineId, body)
    }

    override suspend fun deleteRoutine(routineId: Long): Response<ApiResponseVoid> {
        deleteIds += routineId
        return delete(routineId)
    }

    override suspend fun uploadSession(body: WorkoutSessionUploadRequest): Response<ApiResponseWorkoutSessionUploadResponse> =
        error("루틴 테스트는 기록을 올리지 않는다")

    override suspend fun listSessions(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutRecordListResponse> = error("루틴 테스트는 기록을 읽지 않는다")

    override suspend fun getSession(sessionId: Long): Response<ApiResponseWorkoutRecordDetailResponse> = error("루틴 테스트는 기록을 읽지 않는다")

    /** 일정 목록 응답을 만드는 함수. 기본은 빈 목록 */
    var schedules: suspend () -> Response<ApiResponseWorkoutScheduleListResponse> = { scheduleList(emptyList()) }
    val scheduleRanges = mutableListOf<Pair<String, String>>()

    override suspend fun listSchedules(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutScheduleListResponse> {
        scheduleRanges += from to to
        return schedules()
    }

    var createScheduleResponse: suspend (WorkoutScheduleCreateRequest) -> Response<ApiResponseWorkoutScheduleResponse> = {
        error("createSchedule 응답 미설정")
    }
    var moveScheduleResponse: suspend (Long, WorkoutScheduleMoveRequest) -> Response<ApiResponseWorkoutScheduleResponse> = { _, _ ->
        error("moveSchedule 응답 미설정")
    }
    var deleteScheduleResponse: suspend (Long) -> Response<ApiResponseVoid> = { error("deleteSchedule 응답 미설정") }
    val createScheduleBodies = mutableListOf<WorkoutScheduleCreateRequest>()
    val moveScheduleBodies = mutableListOf<Pair<Long, WorkoutScheduleMoveRequest>>()
    val deleteScheduleIds = mutableListOf<Long>()

    override suspend fun createSchedule(body: WorkoutScheduleCreateRequest): Response<ApiResponseWorkoutScheduleResponse> {
        createScheduleBodies += body
        return createScheduleResponse(body)
    }

    override suspend fun moveSchedule(
        scheduleId: Long,
        body: WorkoutScheduleMoveRequest,
    ): Response<ApiResponseWorkoutScheduleResponse> {
        moveScheduleBodies += scheduleId to body
        return moveScheduleResponse(scheduleId, body)
    }

    override suspend fun deleteSchedule(scheduleId: Long): Response<ApiResponseVoid> {
        deleteScheduleIds += scheduleId
        return deleteScheduleResponse(scheduleId)
    }

    var recommendation: suspend (Int, String) -> Response<ApiResponseRoutineRecommendationResponse> = { _, _ ->
        error("previewRoutineRecommendation 응답 미설정")
    }
    var saveRecommended: suspend (RoutineRecommendationSaveRequest) -> Response<ApiResponseRoutineListResponse> = {
        error("saveRecommendedRoutines 응답 미설정")
    }
    val saveRecommendedBodies = mutableListOf<RoutineRecommendationSaveRequest>()

    override suspend fun previewRoutineRecommendation(
        timesPerWeek: Int,
        style: String,
    ): Response<ApiResponseRoutineRecommendationResponse> = recommendation(timesPerWeek, style)

    override suspend fun saveRecommendedRoutines(body: RoutineRecommendationSaveRequest): Response<ApiResponseRoutineListResponse> {
        saveRecommendedBodies += body
        return saveRecommended(body)
    }

    companion object {
        fun schedule(
            json: String,
            status: Int = 200,
        ): Response<ApiResponseWorkoutScheduleResponse> =
            Response.success(
                status,
                NetworkJson.decodeFromString<ApiResponseWorkoutScheduleResponse>("""{"success":true,"data":$json,"error":null}"""),
            )

        fun scheduleList(items: List<String>): Response<ApiResponseWorkoutScheduleListResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseWorkoutScheduleListResponse>(
                    """{"success":true,"data":{"items":[${items.joinToString(",")}]},"error":null}""",
                ),
            )

        fun scheduleJson(
            id: Long,
            routineId: Long?,
            date: String,
            completedSessionId: Long? = null,
        ) = """{"id":$id,"routineId":$routineId,"scheduledDate":"$date","completedSessionId":$completedSessionId}"""

        fun routineList(items: List<String>): Response<ApiResponseRoutineListResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseRoutineListResponse>(
                    """{"success":true,"data":{"items":[${items.joinToString(",")}]},"error":null}""",
                ),
            )

        fun routine(
            json: String,
            status: Int = 200,
        ): Response<ApiResponseRoutineResponse> =
            Response.success(
                status,
                NetworkJson.decodeFromString<ApiResponseRoutineResponse>("""{"success":true,"data":$json,"error":null}"""),
            )

        fun deleted(): Response<ApiResponseVoid> =
            Response.success(NetworkJson.decodeFromString<ApiResponseVoid>("""{"success":true,"data":null,"error":null}"""))

        fun <T> error(
            status: Int,
            code: String,
        ): Response<T> =
            Response.error(
                status,
                """{"success":false,"data":null,"error":{"code":"$code","message":"서버 메시지"}}""".toResponseBody(
                    "application/json".toMediaType(),
                ),
            )

        /** 루틴 JSON 하나. 종목은 [exercises]의 JSON 조각 목록이다 */
        fun routineJson(
            id: Long,
            name: String = "루틴$id",
            exercises: List<String> = listOf(exerciseJson(routineExerciseId = id * 10 + 1, exerciseId = 42, sortOrder = 1)),
        ) = """{"id":$id,"name":"$name","exercises":[${exercises.joinToString(",")}]}"""

        fun exerciseJson(
            routineExerciseId: Long,
            exerciseId: Long,
            sortOrder: Int,
            restSeconds: Int = 90,
            recordType: String = "WEIGHT_REPS",
            weightType: String = "EXTERNAL",
            targets: List<String> = listOf("""{"setNo":1,"targetWeightKg":60,"targetReps":8,"targetDurationSeconds":null}"""),
        ) = """{"routineExerciseId":$routineExerciseId,"exerciseId":$exerciseId,"sortOrder":$sortOrder,"restSeconds":$restSeconds,""" +
            """"recordType":"$recordType","weightType":"$weightType","targets":[${targets.joinToString(",")}]}"""
    }
}
