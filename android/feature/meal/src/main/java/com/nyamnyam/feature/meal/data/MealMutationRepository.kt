package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.MealChangeInput

/**
 * 저장된 오늘 식사의 수정·삭제(REQ-MEAL-09). 기기에 보관하지 않고, 실패해도 다시 보내거나 쌓아 두지 않는다(ADR-0023).
 * 실패는 모두 `ApiException`으로 던진다. 오늘인지의 최종 판단은 서버가 한다(`MEAL_PAST_DAY_LOCKED`).
 */
interface MealMutationRepository {
    /** 수정할 식사를 서버에서 읽는다. 없거나 지운 식사는 `NOT_FOUND`다 */
    suspend fun load(mealId: Long): EditableMeal

    /** 식사를 [input]으로 통째로 바꾼다. 서버가 성공을 알린 뒤에만 반환한다 */
    suspend fun change(
        mealId: Long,
        input: MealChangeInput,
    )

    /** 식사를 지운다. 이미 지운 식사도 성공이다 */
    suspend fun delete(mealId: Long)
}
