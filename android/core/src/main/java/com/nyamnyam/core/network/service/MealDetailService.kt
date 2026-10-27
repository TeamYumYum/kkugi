package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * 저장한 식사 하나와 그 사진을 읽는 Meal 서버 API(`contracts/openapi.json`의 `getMeal`, `getMealPhoto`).
 * 저장·검색·목록의 [MealService]와 나눠 두어, 상세 화면(S15P31E101-255)이 다른 식사 작업과 같은 파일을 고치지 않게 한다.
 */
interface MealDetailService {
    /**
     * 자기 식사 하나를 받는다(REQ-MEAL-08). 사진으로 기록하지 않은 식사는 `photo`가 null이다.
     * 오류: NOT_FOUND 404(없는 식사, 지운 식사, 다른 회원의 식사), INVALID_INPUT 400, MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/meals/{mealId}")
    suspend fun getMeal(
        @Path("mealId") mealId: Long,
    ): Response<ApiResponseMealDetailResponse>

    /**
     * 자기 사진 인식의 사진 바이트를 받는다(REQ-MEAL-12). 응답은 포장 없는 이미지이고 오류만 ApiResponse JSON이다.
     * 응답의 `photoUrl` 문자열로 요청하지 않는다. 인증 헤더가 다른 주소로 새지 않게 기준 주소 아래의 이 경로만 부른다.
     * 오류: NOT_FOUND 404(없거나 다른 회원의 사진 인식), MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/food-recognitions/{recognitionId}/photo")
    suspend fun getMealPhoto(
        @Path("recognitionId") recognitionId: Long,
    ): Response<ResponseBody>
}
