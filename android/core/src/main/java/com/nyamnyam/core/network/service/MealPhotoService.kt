package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMealPhotoRecognitionResponse
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/**
 * Meal 서버 API 가운데 사진 인식(`contracts/openapi.json`의 Meal 태그, S15P31E101-252).
 * 날짜별 목록 작업(S15P31E101-249)과 같은 파일을 동시에 고치지 않으려고 [MealService]와 나눴다. 두 작업이 병합되면 합칠 수 있다.
 */
interface MealPhotoService {
    /**
     * 사진 한 장을 `image` 파트로 보내 인식한다. 201이어도 `status`가 FAILED면 인식 실패이고 후보가 없다.
     * RECOGNIZED의 후보 1-3개는 사진 속 서로 다른 음식이다(REQ-MEAL-02).
     * 오류: INVALID_INPUT 400(파트 없음, 빈 파일), CONTENT_TOO_LARGE 413(10MB 초과), UNSUPPORTED_MEDIA_TYPE 415(JPEG·PNG·WebP 아님),
     * MEMBER_NOT_ONBOARDED 403, CONFLICT 409(다른 회원이 쓴 clientUuid)
     *
     * [clientUuid]는 사진마다 만든 요청 식별 값이다. 같은 사진을 다시 보낼 때 같은 값을 쓰면 서버가 기존 사진 인식을 200으로 돌려준다(S15P31E101-719).
     */
    @Multipart
    @POST("api/v1/food-recognitions")
    suspend fun recognizeMealPhoto(
        @Part image: MultipartBody.Part,
        @Part("clientUuid") clientUuid: RequestBody,
    ): Response<ApiResponseMealPhotoRecognitionResponse>
}
