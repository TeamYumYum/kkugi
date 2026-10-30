package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * 저장한 식사 하나를 읽는 Meal 서버 API(`contracts/openapi.json`의 `getMeal`).
 * 저장·검색·목록의 [MealService]와 나눠 두어, 상세 화면(S15P31E101-255)이 다른 식사 작업과 같은 파일을 고치지 않게 한다.
 * 사진 바이트는 이 서비스로 받지 않는다. 응답의 `photo.photoUrl`을 [com.nyamnyam.core.network.PhotoDownloader]로 받는다(S15P31E101-388).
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
}
