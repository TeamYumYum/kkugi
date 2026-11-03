package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.data.model.HomeDietWeek
import com.nyamnyam.feature.home.data.model.HomeLastMeal
import com.nyamnyam.feature.home.data.model.HomeStreaks
import com.nyamnyam.feature.home.data.model.HomeWorkoutWeek
import com.nyamnyam.feature.home.data.model.TodayCalorie

/**
 * ViewModel이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 홈은 다른 컨텍스트의 공개 조회 API를 읽기만 한다. 서버 쓰기와 기기 저장은 두지 않는다(ADR-0028).
 */
interface HomeRepository {
    suspend fun loadLastMeal(): HomeLastMeal? = null

    /** Optional expanded summary sources. Existing implementations remain compatible. */
    suspend fun loadDietWeek(): HomeDietWeek? = null

    suspend fun loadWorkoutWeek(): HomeWorkoutWeek? = null

    /** 식단·운동 스트릭의 현재 값을 가져온다. 실패하면 `ApiException`을 던진다. 연결 실패는 `ApiException.NETWORK`다 */
    suspend fun loadStreaks(): HomeStreaks

    /** 한국 시간 오늘의 목표·섭취·남은 칼로리를 가져온다. 실패는 [loadStreaks]와 같다 */
    suspend fun loadTodayCalorie(): TodayCalorie
}
