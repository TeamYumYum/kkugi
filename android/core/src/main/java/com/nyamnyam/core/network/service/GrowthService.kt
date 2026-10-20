package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseGrowthSummaryResponse
import retrofit2.Response
import retrofit2.http.GET

/** Growth 서버 API(`contracts/openapi.json`의 Growth 태그). 만들고 부르는 방법은 android/README.md "서버 호출"을 따른다. */
interface GrowthService {
    /** 내 꾸기와 식단·운동 스트릭, 이번 주 하루 판정 결과. 오류: UNAUTHORIZED 401, MEMBER_NOT_ONBOARDED 403 */
    @GET("api/v1/growth/me")
    suspend fun me(): Response<ApiResponseGrowthSummaryResponse>
}
