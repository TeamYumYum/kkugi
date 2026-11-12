package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutRecordListResponse
import com.nyamnyam.core.network.service.WorkoutService
import retrofit2.Response
import java.io.IOException

/** 기록 조회 API 대역. 응답은 JSON 문자열을 [NetworkJson]으로 읽어 만든다. 보낸 기간과 상세 ID를 기록한다 */
class FakeRecordWorkoutService : WorkoutService by FakeRoutineWorkoutService() {
    var list: suspend () -> Response<ApiResponseWorkoutRecordListResponse> = { recordList(emptyList()) }
    var detail: suspend (Long) -> Response<ApiResponseWorkoutRecordDetailResponse> = { error("detail 응답 미설정") }
    val listRanges = mutableListOf<Pair<String, String>>()
    val detailIds = mutableListOf<Long>()

    override suspend fun listSessions(
        from: String,
        to: String,
    ): Response<ApiResponseWorkoutRecordListResponse> {
        listRanges += from to to
        return list()
    }

    override suspend fun getSession(sessionId: Long): Response<ApiResponseWorkoutRecordDetailResponse> {
        detailIds += sessionId
        return detail(sessionId)
    }

    companion object {
        fun recordList(items: List<String>): Response<ApiResponseWorkoutRecordListResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseWorkoutRecordListResponse>(
                    """{"success":true,"data":{"items":[${items.joinToString(",")}]},"error":null}""",
                ),
            )

        fun recordDetail(json: String): Response<ApiResponseWorkoutRecordDetailResponse> =
            Response.success(
                NetworkJson.decodeFromString<ApiResponseWorkoutRecordDetailResponse>("""{"success":true,"data":$json,"error":null}"""),
            )

        /** 연결 실패. apiCall이 NETWORK로 바꾼다 */
        fun <T> offline(): Response<T> = throw IOException("연결 없음")

        fun summaryJson(
            id: Long,
            clientUuid: String,
            endedAt: String,
            routineName: String? = null,
            startedAt: String = "2026-10-20T10:00:00+09:00",
            exerciseCount: Int = 1,
            newRecordExercises: String = "",
        ) = """{"id":$id,"clientUuid":"$clientUuid","routineId":${if (routineName == null) "null" else "1"},""" +
            """"routineName":${routineName?.let { "\"$it\"" } ?: "null"},"scheduledDate":null,""" +
            """"startedAt":"$startedAt","endedAt":"$endedAt","exerciseCount":$exerciseCount,""" +
            """"newRecordExercises":[$newRecordExercises]}"""

        /** `newRecordExercises` 항목 하나 */
        fun newRecordExerciseJson(
            exerciseId: Long,
            exerciseName: String,
        ) = """{"exerciseId":$exerciseId,"exerciseName":"$exerciseName","reps":8,"weightKg":82.5}"""
    }
}
