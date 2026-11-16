package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseMealPhotoRecognitionResponse
import com.nyamnyam.core.network.service.MealPhotoService
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response

/** 받은 파트를 남기고 정해 둔 JSON을 돌려주는 서비스. */
class FakeMealPhotoService(
    private val body: String,
) : MealPhotoService {
    val parts = mutableListOf<MultipartBody.Part>()
    val clientUuids = mutableListOf<RequestBody>()

    override suspend fun recognizeMealPhoto(
        image: MultipartBody.Part,
        clientUuid: RequestBody,
    ): Response<ApiResponseMealPhotoRecognitionResponse> {
        parts += image
        clientUuids += clientUuid
        return Response.success(201, NetworkJson.decodeFromString<ApiResponseMealPhotoRecognitionResponse>(body))
    }
}
