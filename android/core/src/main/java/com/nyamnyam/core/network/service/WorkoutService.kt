package com.nyamnyam.core.network.service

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
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Workout 운동 목록·루틴·기록 업로드 API(`contracts/openapi.json`의 Workout 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface WorkoutService {
    /** 본인의 종목별 현재 최고 기록을 반복 횟수 오름차순으로 받는다. 처음 보관한 기준선도 포함한다. */
    @GET("api/v1/personal-records")
    suspend fun getPersonalRecords(
        @Query("exerciseId") exerciseId: Long,
    ): Response<ApiResponsePersonalRecordListResponse>

    /**
     * 제공 중인 운동을 한국어 이름순으로 한 페이지 받는다. 폰은 전체 사본만 받으므로 검색 조건(keyword, bodyPart)은 두지 않았다.
     * 오류: INVALID_INPUT 400(page 0-10000, size 1-100 밖), MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/exercises")
    suspend fun search(
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<ApiResponseExercisePageResponse>

    /** 본인의 전체 루틴 구성을 루틴 ID 오름차순으로 받는다. 페이징이 없다(S15P31E101-96 Q2). 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403 */
    @GET("api/v1/routines")
    suspend fun listRoutines(): Response<ApiResponseRoutineListResponse>

    /** 루틴 하나의 전체 구성. 없거나 타인 것이면 WORKOUT_ROUTINE_NOT_FOUND 404 */
    @GET("api/v1/routines/{routineId}")
    suspend fun getRoutine(
        @Path("routineId") routineId: Long,
    ): Response<ApiResponseRoutineResponse>

    /**
     * 루틴을 만든다. 201. 자동 재시도하지 않는다(API 규약 7장, 멱등 키 없음).
     * 오류: INVALID_INPUT 400(구조), WORKOUT_ROUTINE_INVALID 400(이름·범위·방식), WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE 400(중단·없는 종목)
     */
    @POST("api/v1/routines")
    suspend fun createRoutine(
        @Body body: RoutineSaveRequest,
    ): Response<ApiResponseRoutineResponse>

    /**
     * 전체 교체. 기존 항목은 routineExerciseId로 유지하고, null이면 새 항목, 빠지면 삭제한다(S15P31E101-96 Q3).
     * 오류: createRoutine과 같은 400, WORKOUT_ROUTINE_NOT_FOUND 404
     */
    @PUT("api/v1/routines/{routineId}")
    suspend fun replaceRoutine(
        @Path("routineId") routineId: Long,
        @Body body: RoutineSaveRequest,
    ): Response<ApiResponseRoutineResponse>

    /** 루틴과 미시작 일정을 함께 지운다(D06). 200, data는 null. 이미 지웠거나 타인 것이면 WORKOUT_ROUTINE_NOT_FOUND 404 */
    @DELETE("api/v1/routines/{routineId}")
    suspend fun deleteRoutine(
        @Path("routineId") routineId: Long,
    ): Response<ApiResponseVoid>

    /**
     * 주당 횟수와 운동 방식([style]: FULL_BODY·SPLIT)으로 추천 묶음을 받는다. 건강 목표는 서버가 프로필에서 읽는다(REQ-WORKOUT-32).
     * 오류: INVALID_INPUT 400(횟수 1-7 밖, 모르는 방식), UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/routine-recommendations")
    suspend fun previewRoutineRecommendation(
        @Query("timesPerWeek") timesPerWeek: Int,
        @Query("style") style: String,
    ): Response<ApiResponseRoutineRecommendationResponse>

    /**
     * 고른 추천 루틴을 새 루틴으로 모두 저장하거나 하나도 저장하지 않는다. 200, 응답은 이번에 만든 루틴만이다.
     * 멱등 키가 없어 자동 재시도하지 않는다(API 규약 7장). 응답이 유실되면 루틴 목록으로 확인한다.
     * 오류: INVALID_INPUT 400(구조·개수), WORKOUT_ROUTINE_INVALID 400(키·자리), WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE 400(없거나 꺼진 운동)
     */
    @POST("api/v1/routine-recommendations/routines")
    suspend fun saveRecommendedRoutines(
        @Body body: RoutineRecommendationSaveRequest,
    ): Response<ApiResponseRoutineListResponse>

    /**
     * 끝난 운동 기록을 올린다. 새 기록은 201, 같은 clientUuid·같은 내용의 재전송은 200이다(API 규약 7장). 백그라운드 전송만 부른다(S15P31E101-100).
     * 오류: INVALID_INPUT 400, WORKOUT_SESSION_CONTENT_CONFLICT·WORKOUT_SESSION_DELETED·WORKOUT_SESSION_CLIENT_UUID_CONFLICT·
     * WORKOUT_SCHEDULE_ALREADY_COMPLETED 409, 최초 저장 경합 500
     */
    @POST("api/v1/workout-sessions")
    suspend fun uploadSession(
        @Body body: WorkoutSessionUploadRequest,
    ): Response<ApiResponseWorkoutSessionUploadResponse>

    /**
     * 운동 종료 시각의 한국 날짜가 [from]-[to](양 끝 포함, yyyy-MM-dd, 366일 이하) 안인 본인 완료 기록 전체. 종료 시각 오름차순, 페이징 없음.
     * 오류: INVALID_INPUT·WORKOUT_SESSION_RANGE_INVALID 400, UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/workout-sessions")
    suspend fun listSessions(
        @Query("from") from: String,
        @Query("to") to: String,
    ): Response<ApiResponseWorkoutRecordListResponse>

    /** 본인 완료 기록 하나의 시작·종료 구성. 없거나 타인·삭제 표식 기록이면 WORKOUT_SESSION_NOT_FOUND 404 */
    @GET("api/v1/workout-sessions/{sessionId}")
    suspend fun getSession(
        @Path("sessionId") sessionId: Long,
    ): Response<ApiResponseWorkoutRecordDetailResponse>

    /**
     * 양 끝을 포함한 기간의 본인 일정 전체를 예정일·일정 ID 오름차순으로 받는다. 지난 미수행·완료 일정도 온다. 날짜는 yyyy-MM-dd다.
     * 오류: INVALID_INPUT 400(형식·순서), WORKOUT_SCHEDULE_INVALID 400(기간 366일 이상), UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/workout-schedules")
    suspend fun listSchedules(
        @Query("from") from: String,
        @Query("to") to: String,
    ): Response<ApiResponseWorkoutScheduleListResponse>

    /**
     * 본인 루틴을 예정일(한국 날짜 오늘 이후)에 예약한다. 201. 멱등 키가 없어 자동 재시도하지 않는다(API 규약 7장). 응답이 유실되면 기간 조회로 확인한다.
     * 오류: INVALID_INPUT·WORKOUT_SCHEDULE_INVALID 400(오늘 이전), UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403, WORKOUT_ROUTINE_NOT_FOUND 404
     */
    @POST("api/v1/workout-schedules")
    suspend fun createSchedule(
        @Body body: WorkoutScheduleCreateRequest,
    ): Response<ApiResponseWorkoutScheduleResponse>

    /**
     * 미완료 일정의 예정일을 바꾼다. 과거 날짜도 된다.
     * 오류: INVALID_INPUT·WORKOUT_SCHEDULE_INVALID 400, WORKOUT_SCHEDULE_NOT_FOUND 404, WORKOUT_SCHEDULE_ALREADY_COMPLETED 409
     */
    @PATCH("api/v1/workout-schedules/{scheduleId}")
    suspend fun moveSchedule(
        @Path("scheduleId") scheduleId: Long,
        @Body body: WorkoutScheduleMoveRequest,
    ): Response<ApiResponseWorkoutScheduleResponse>

    /** 완료 기록이 없는 본인 일정을 지운다. 200, data는 null. 이미 지웠거나 타인 것이면 WORKOUT_SCHEDULE_NOT_FOUND 404, 완료 연결이면 409 */
    @DELETE("api/v1/workout-schedules/{scheduleId}")
    suspend fun deleteSchedule(
        @Path("scheduleId") scheduleId: Long,
    ): Response<ApiResponseVoid>
}
