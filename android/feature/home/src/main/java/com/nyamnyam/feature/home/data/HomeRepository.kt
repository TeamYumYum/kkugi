package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.TodayCalorie
import java.time.LocalDate

/**
 * ViewModel이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 홈은 다른 컨텍스트의 공개 조회 API를 읽기만 한다. 서버 쓰기와 기기 저장은 두지 않는다(ADR-0028).
 * 예외는 마지막 끼니 다시 추천 요청([refreshLastMeal]) 하나다. 홈 카드에서만 누르는 버튼이라 홈이 직접 부른다.
 */
interface HomeRepository {
    /** 한국 시간 오늘의 마지막 끼니 추천. 실패하면 `ApiException`을 던진다 */
    suspend fun loadLastMeal(): HomeLastMeal? = null

    /** [date]의 마지막 끼니 추천. 다시 추천의 진행을 같은 날짜로 다시 읽을 때 쓴다. 실패는 [loadLastMeal]과 같다 */
    suspend fun loadLastMeal(date: LocalDate): HomeLastMeal? = null

    /**
     * [date]의 마지막 끼니 다시 추천을 요청한다(`POST .../{date}/refresh`). 홈이 하는 유일한 서버 쓰기다.
     * 서버가 받은 직후 상태를 돌려준다. 정상 접수는 [HomeLastMeal.refreshing]이 true다.
     * 거절은 `ApiException`이며 코드는 `LAST_MEAL_REFRESH_IN_PROGRESS`·`LAST_MEAL_REFRESH_UNAVAILABLE`(409) 등이다.
     */
    suspend fun refreshLastMeal(date: LocalDate): HomeLastMeal = throw UnsupportedOperationException("다시 추천을 지원하지 않는다")

    /** Optional expanded summary sources. Existing implementations remain compatible. */
    suspend fun loadDietWeek(): HomeDietWeek? = null

    suspend fun loadWorkoutWeek(): HomeWorkoutWeek? = null

    /**
     * 프로필이 바뀌어 목표 칼로리를 다시 계산할지 묻는 중인가(계획 조회의 `recalcPending`, REQ-COACH-17). 읽기만 한다.
     * 고르는 일은 Coaching의 목표 칼로리 화면이 한다(ADR-0028, S15P31E101-577). 알 수 없으면 null이다.
     */
    suspend fun loadRecalcPending(): Boolean? = null

    /**
     * 가장 최근 주간 리포트의 주 시작일(`GET /api/v1/weekly-reports/me/latest`). 홈 요약 시트의 "지난주 리포트" 링크가 쓴다.
     * 리포트가 아직 없으면 null이다. 그 밖의 실패는 `ApiException`으로 던진다(S15P31E101-601 D9)
     */
    suspend fun loadLatestReportWeek(): LocalDate? = null

    /**
     * 안 읽은 알림 수(`GET /api/v1/members/me/notifications/unread-count`). 홈 종 아이콘의 점이 쓴다(S15P31E101-615 D5).
     * 실패는 `ApiException`으로 던진다. 홈은 실패하면 점을 숨긴다
     */
    suspend fun loadUnreadNotificationCount(): Long = 0

    /** 식단·운동 스트릭의 현재 값을 가져온다. 실패하면 `ApiException`을 던진다. 연결 실패는 `ApiException.NETWORK`다 */
    suspend fun loadStreaks(): HomeStreaks

    /** 한국 시간 오늘의 목표·섭취·남은 칼로리를 가져온다. 실패는 [loadStreaks]와 같다 */
    suspend fun loadTodayCalorie(): TodayCalorie
}
