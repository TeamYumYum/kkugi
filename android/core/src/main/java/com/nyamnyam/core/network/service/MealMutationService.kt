package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseChangedMealResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.MealChangeRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.Path

/**
 * 저장한 식사의 조회·수정·삭제(`contracts/openapi.json`의 Meal 태그, REQ-MEAL-09). 만드는 방법은 android/README.md "서버 호출"을 따른다.
 * 기록·검색·목록은 [MealService]에 있다. 수정·삭제 화면만 쓰는 호출을 따로 두어 두 서비스의 변경이 서로 겹치지 않게 한다(S15P31E101-256).
 */
interface MealMutationService {
    /** 자기 식사 하나. 오류: NOT_FOUND 404(없거나 지웠거나 다른 회원의 식사), MEMBER_NOT_ONBOARDED 403 */
    @GET("api/v1/meals/{mealId}")
    suspend fun getMeal(
        @Path("mealId") mealId: Long,
    ): Response<ApiResponseMealDetailResponse>

    /**
     * 오늘 식사의 시각·구분·음식 전체를 바꾼다. 항목 목록은 보낸 것으로 통째로 바뀐다.
     * 오류: MEAL_EATEN_AT_OUT_OF_RANGE·MEAL_ITEM_REQUIRED·INVALID_INPUT 400, NOT_FOUND 404,
     * MEAL_PAST_DAY_LOCKED·MEAL_ALREADY_DELETED·CONFLICT 409(CONFLICT는 바뀐 것이 없다)
     */
    @PATCH("api/v1/meals/{mealId}")
    suspend fun changeMeal(
        @Path("mealId") mealId: Long,
        @Body request: MealChangeRequest,
    ): Response<ApiResponseChangedMealResponse>

    /** 오늘 식사를 지운다. 이미 지운 식사도 200이며 data는 null이다. 오류: NOT_FOUND 404, MEAL_PAST_DAY_LOCKED·CONFLICT 409 */
    @DELETE("api/v1/meals/{mealId}")
    suspend fun deleteMeal(
        @Path("mealId") mealId: Long,
    ): Response<ApiResponseVoid>
}
