package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.MealDetail

/**
 * 식사 상세 화면이 의존하는 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)과 DTO ↔ 모델 매핑은 구현([DefaultMealDetailRepository])에 숨긴다.
 */
interface MealDetailRepository {
    /** 저장한 식사 하나를 서버에서 읽는다. 실패는 `ApiException`이며, 없거나 지운 식사는 코드 `NOT_FOUND`다 */
    suspend fun loadMeal(mealId: Long): MealDetail

    /**
     * 상세가 준 사진 주소 [photoUrl]에서 사진 바이트를 읽는다. 기기에 저장하지 않는다(ADR-0023). 실패는 `ApiException`이며,
     * 주소가 만료됐으면 코드 `PHOTO_URL_EXPIRED`다. 이때는 상세를 다시 읽어 새 주소를 받는다
     */
    suspend fun loadPhoto(photoUrl: String): ByteArray

    /** 서명 주소가 바뀌어도 같은 식사의 사진을 메모리에서 재사용한다. */
    suspend fun loadPhoto(
        mealId: Long,
        photoUrl: String,
    ): ByteArray = loadPhoto(photoUrl)
}
