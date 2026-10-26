package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.FoodPage

/**
 * 음식 검색(REQ-MEAL-06). 결과는 기기에 보관하지 않고 매번 서버에서 읽는다(ADR-0023).
 * 실패는 `ApiException`으로 던지며, 네트워크 실패의 코드는 `ApiException.NETWORK`다.
 */
interface FoodSearchRepository {
    /**
     * @param keyword 앞뒤 공백을 지운 한 글자 이상의 검색어
     * @param page 0부터 시작하는 페이지 번호. 한 페이지는 [PAGE_SIZE]개다
     */
    suspend fun search(
        keyword: String,
        page: Int,
    ): FoodPage

    companion object {
        /** 계약의 페이지 크기 상한(Q-MEAL-06) */
        const val PAGE_SIZE = 20
    }
}
