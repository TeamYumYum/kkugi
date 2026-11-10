package com.nyamnyam.feature.workout.data.upload

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseWorkoutSessionUploadResponse
import com.nyamnyam.core.network.generated.model.WorkoutSessionUploadRequest
import com.nyamnyam.core.network.service.WorkoutService
import com.nyamnyam.feature.workout.data.FakeRoutineWorkoutService
import retrofit2.Response
import java.util.UUID

/**
 * 업로드 API 대역. 기본 동작은 서버와 같다: 처음 보는 UUID는 저장하고 201, 저장된 UUID는 200(API 규약 7장).
 * [respond]를 바꾸면 그 응답을 낸다. 업로드 밖의 API는 부르지 않는다
 */
class FakeUploadService : WorkoutService by FakeRoutineWorkoutService() {
    /** 서버에 저장된 기록. UUID당 하나다 */
    val saved = linkedMapOf<UUID, WorkoutSessionUploadRequest>()
    val requests = mutableListOf<WorkoutSessionUploadRequest>()
    var respond: suspend (WorkoutSessionUploadRequest) -> Response<ApiResponseWorkoutSessionUploadResponse> = { store(it) }

    override suspend fun uploadSession(body: WorkoutSessionUploadRequest): Response<ApiResponseWorkoutSessionUploadResponse> {
        requests += body
        return respond(body)
    }

    /** 서버처럼 저장하고 201, 이미 있으면 200 */
    fun store(body: WorkoutSessionUploadRequest): Response<ApiResponseWorkoutSessionUploadResponse> {
        val status = if (body.clientUuid in saved) 200 else 201
        saved.putIfAbsent(body.clientUuid, body)
        return ok(body.clientUuid, status)
    }

    companion object {
        fun ok(
            uuid: UUID,
            status: Int,
        ): Response<ApiResponseWorkoutSessionUploadResponse> =
            Response.success(
                status,
                NetworkJson.decodeFromString<ApiResponseWorkoutSessionUploadResponse>(
                    """{"success":true,"data":{"id":1,"clientUuid":"$uuid",""" +
                        """"totalVolumeKg":0,"newRecords":[],"newBadges":[]},"error":null}""",
                ),
            )

        fun failure(
            status: Int,
            code: String,
        ): Response<ApiResponseWorkoutSessionUploadResponse> = FakeRoutineWorkoutService.error(status, code)
    }
}
