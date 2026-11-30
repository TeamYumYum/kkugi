package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.EditableMeal
import com.nyamnyam.feature.meal.data.model.MealChangeInput

/**
 * 저장된 오늘 식사의 수정·삭제(REQ-MEAL-09). 기기에 보관하지 않고, 실패해도 스스로 다시 보내거나 쌓아 두지 않는다(ADR-0023).
 * 실패는 `ApiException`으로 던진다. 오늘인지의 최종 판단은 서버가 한다(`MEAL_PAST_DAY_LOCKED`).
 *
 * 수정·삭제는 조건부 쓰기다(docs/design/models/meal.md 7장). [EditableMeal.version]을 `If-Match`로 보내고, 그사이 다른 기기가 식사를
 * 바꿨으면 [MealVersionConflictException]을 던진다. [idempotencyKey]는 회원의 한 번의 저장·삭제 의도마다 하나이며, 같은 의도를 다시
 * 보낼 때(응답을 받지 못한 재시도) 같은 값을 넘긴다. 서버는 이미 성공한 키면 다시 적용하지 않고 처음 응답을 돌려준다.
 */
interface MealMutationRepository {
    /** 수정할 식사를 서버에서 읽는다. 없거나 지운 식사는 `NOT_FOUND`다 */
    suspend fun load(mealId: Long): EditableMeal

    /**
     * 식사를 [input]으로 통째로 바꾼다. 서버가 성공을 알린 뒤에만 반환하며, 바뀐 뒤의 식사 버전을 돌려준다.
     *
     * @param expectedVersion 마지막으로 읽은 식사 버전
     * @throws MealVersionConflictException 그사이 다른 요청이 식사를 바꿨다. 아무것도 바뀌지 않았다
     */
    suspend fun change(
        mealId: Long,
        expectedVersion: Long,
        input: MealChangeInput,
        idempotencyKey: String,
    ): Long

    /**
     * 식사를 지운다. 이미 지운 식사도 성공이다.
     *
     * @param expectedVersion 마지막으로 읽은 식사 버전
     * @throws MealVersionConflictException 그사이 다른 요청이 식사를 바꿨다. 지우지 않았다
     */
    suspend fun delete(
        mealId: Long,
        expectedVersion: Long,
        idempotencyKey: String,
    )
}

/**
 * 409 `MEAL_VERSION_CONFLICT`. 회원이 본 뒤 다른 기기나 요청이 식사를 먼저 바꿔, 서버가 아무것도 바꾸지 않았다.
 * 덮어쓰지 않도록 저장소가 최신 식사를 다시 읽어 담는다.
 *
 * @property latest 다시 읽은 최신 식사. 다시 읽지 못했으면 null이다(지워졌으면 이 예외 대신 `NOT_FOUND`를 던진다)
 */
class MealVersionConflictException(
    val latest: EditableMeal?,
    cause: Throwable? = null,
) : Exception("MEAL_VERSION_CONFLICT", cause)
