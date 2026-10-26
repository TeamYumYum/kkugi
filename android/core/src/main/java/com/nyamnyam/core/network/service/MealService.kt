package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseDailyMealsResponse
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealResponse
import com.nyamnyam.core.network.generated.model.MealSaveRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query

/** Meal 서버 API(`contracts/openapi.json`의 Meal 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface MealService {
    /** 같은 UUID와 revision을 재전송하면 서버가 같은 식사를 돌려준다(REQ-MEAL-06). */
    @POST("api/v1/meals")
    suspend fun saveMeal(
        @Body request: MealSaveRequest,
    ): Response<ApiResponseMealResponse>

    /**
     * 이름에 [keyword]가 들어 있는 음식을 이름순으로 한 페이지 받는다(REQ-MEAL-06). 없으면 빈 목록이다.
     * 오류: INVALID_INPUT 400(keyword가 비었거나 50자 초과, page 0-10000, size 1-20 밖), MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/foods")
    suspend fun searchFoods(
        @Query("keyword") keyword: String,
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<ApiResponseFoodSearchResponse>

    /**
     * 식사한 시각의 한국 날짜가 [date](yyyy-MM-dd)인 자기 식사를 시각 오름차순으로, 하루 합계와 함께 받는다(REQ-MEAL-08).
     * 기록이 없는 날은 빈 목록과 0 합계다. 오류: INVALID_INPUT 400(형식·범위 밖), MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/meals")
    suspend fun listMealsByDate(
        @Query("date") date: String,
    ): Response<ApiResponseDailyMealsResponse>
}
