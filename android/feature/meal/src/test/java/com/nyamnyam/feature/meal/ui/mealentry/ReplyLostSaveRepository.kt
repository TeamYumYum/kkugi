package com.nyamnyam.feature.meal.ui.mealentry

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.MealSaveInput
import com.nyamnyam.feature.meal.data.MealSaveRepository
import com.nyamnyam.feature.meal.data.SavedMeal
import java.math.BigDecimal

/**
 * 서버처럼 같은 UUID의 식사를 하나만 둔다(멱등). 처음 [lostReplies]번은 저장한 뒤 응답이 끊기고(읽기 타임아웃),
 * 그다음 [rejections]번은 저장하지 않고 500으로 답한다.
 * [ApiException.NETWORK]은 ApiCall이 연결 실패와 읽기 타임아웃을 함께 바꾼 코드다.
 */
internal class ReplyLostSaveRepository(
    private var lostReplies: Int,
    private var rejections: Int = 0,
) : MealSaveRepository {
    val inputs = mutableListOf<MealSaveInput>()
    val meals = mutableMapOf<String, SavedMeal>()

    override suspend fun save(input: MealSaveInput): SavedMeal {
        inputs += input
        if (lostReplies == 0 && rejections > 0) {
            rejections--
            throw ApiException(500, "INTERNAL_ERROR")
        }
        val meal = meals.getOrPut(input.clientUuid) { SavedMeal(42, input.mealType, listOf("김밥"), BigDecimal("350")) }
        if (lostReplies > 0) {
            lostReplies--
            throw ApiException(null, ApiException.NETWORK)
        }
        return meal
    }
}
