package com.nyamnyam.core.network.service

import com.nyamnyam.core.network.generated.model.ApiResponseWeeklyReportResponse
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.Path

/**
 * 주간 리포트 서버 API(`contracts/openapi.json`의 Coaching 태그, S15P31E101-460 D9). 리포트는 서버가 월요일에 만들고 폰은 읽기만 한다.
 * [CoachingService]와 나눈 것은 그 인터페이스를 흉내 내는 다른 기능의 테스트 구현을 건드리지 않기 위해서다(S15P31E101-461).
 */
interface WeeklyReportService {
    /** 가장 최근 주의 리포트. 성장 탭 카드가 쓴다. 오류: NOT_FOUND 404(아직 없음), MEMBER_NOT_ONBOARDED 403, UNAUTHORIZED 401 */
    @GET("api/v1/weekly-reports/me/latest")
    suspend fun getLatestWeeklyReport(): Response<ApiResponseWeeklyReportResponse>

    /**
     * 그 주(월요일 `yyyy-MM-dd`)의 리포트. 알림 탭과 카드 탭이 쓴다.
     * 오류: INVALID_INPUT 400(월요일이 아님), NOT_FOUND 404, MEMBER_NOT_ONBOARDED 403, UNAUTHORIZED 401
     */
    @GET("api/v1/weekly-reports/me/{weekStartDate}")
    suspend fun getWeeklyReport(
        @Path("weekStartDate") weekStartDate: String,
    ): Response<ApiResponseWeeklyReportResponse>
}
