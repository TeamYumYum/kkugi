package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseChangedMealResponse
import com.nyamnyam.core.network.generated.model.ApiResponseMealDetailResponse
import com.nyamnyam.core.network.generated.model.ApiResponseVoid
import com.nyamnyam.core.network.generated.model.MealChangeRequest
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.Path

/**
 * 저장한 식사의 조회·수정·삭제(`contracts/openapi.json`의 Meal 태그, REQ-MEAL-09). 만드는 방법은 android/README.md "서버 호출"을 따른다.
 * 기록·검색·목록은 [MealService]에 있다. 수정·삭제 화면만 쓰는 호출을 따로 두어 두 서비스의 변경이 서로 겹치지 않게 한다(S15P31E101-256).
 *
 * 수정·삭제는 조건부 쓰기다(docs/design/models/meal.md 7장). `If-Match`에 마지막으로 읽은 식사 `version`을 보내고, 다르면 서버가
 * 아무것도 바꾸지 않고 409 `MEAL_VERSION_CONFLICT`로 알린다. `Idempotency-Key`는 같은 요청을 다시 보낼 때 재사용하며, 이미 성공한 키면
 * 서버가 다시 적용하지 않고 처음 응답을 돌려준다(24시간). null이면 헤더를 보내지 않는다.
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
     * MEAL_PAST_DAY_LOCKED·MEAL_ALREADY_DELETED·CONFLICT·MEAL_VERSION_CONFLICT 409(CONFLICT는 바뀐 것이 없다),
     * IDEMPOTENCY_KEY_CONFLICT·IDEMPOTENCY_KEY_IN_PROGRESS 409
     *
     * @param ifMatch 마지막으로 읽은 식사 버전. 따옴표 없는 정수나 RFC 9110 ETag(`"3"`)
     */
    @PATCH("api/v1/meals/{mealId}")
    suspend fun changeMeal(
        @Path("mealId") mealId: Long,
        @Header("If-Match") ifMatch: String,
        @Header("Idempotency-Key") idempotencyKey: String?,
        @Body request: MealChangeRequest,
    ): Response<ApiResponseChangedMealResponse>

    /**
     * 오늘 식사를 지운다. 이미 지운 식사는 버전과 관계없이 200이며 data는 null이다.
     * 오류: NOT_FOUND 404, MEAL_PAST_DAY_LOCKED·CONFLICT·MEAL_VERSION_CONFLICT·IDEMPOTENCY_KEY_CONFLICT·IDEMPOTENCY_KEY_IN_PROGRESS 409
     */
    @DELETE("api/v1/meals/{mealId}")
    suspend fun deleteMeal(
        @Path("mealId") mealId: Long,
        @Header("If-Match") ifMatch: String,
        @Header("Idempotency-Key") idempotencyKey: String?,
    ): Response<ApiResponseVoid>
}
