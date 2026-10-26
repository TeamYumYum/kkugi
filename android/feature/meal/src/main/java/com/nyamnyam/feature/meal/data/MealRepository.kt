package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.DailyMeals
import java.time.LocalDate

/**
 * 식단 탭이 의존하는 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)과 DTO ↔ 모델 매핑은 구현([DefaultMealRepository])에 숨긴다.
 */
interface MealRepository {
    /** [date](한국 날짜)의 식사 목록과 하루 합계를 서버에서 읽는다. 실패는 `ApiException`이다 */
    suspend fun loadDay(date: LocalDate): DailyMeals
}
