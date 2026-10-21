package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseExercisePageResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Query

/** Workout 운동 목록 API(`contracts/openapi.json`의 Workout 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface WorkoutService {
    /**
     * 제공 중인 운동을 한국어 이름순으로 한 페이지 받는다. 폰은 전체 사본만 받으므로 검색 조건(keyword, bodyPart)은 두지 않았다.
     * 오류: INVALID_INPUT 400(page 0-10000, size 1-100 밖), MEMBER_NOT_ONBOARDED 403
     */
    @GET("api/v1/exercises")
    suspend fun search(
        @Query("page") page: Int,
        @Query("size") size: Int,
    ): Response<ApiResponseExercisePageResponse>
}
