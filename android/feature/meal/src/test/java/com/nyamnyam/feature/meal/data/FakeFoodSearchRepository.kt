package com.nyamnyam.feature.meal.data

import com.nyamnyam.feature.meal.data.model.Food
import com.nyamnyam.feature.meal.data.model.FoodPage
import java.math.BigDecimal

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06). [respond]가 요청마다 결과를 정하고, 받은 요청은 [requests]에 남는다.
 */
class FakeFoodSearchRepository(
    var respond: suspend (keyword: String, page: Int) -> FoodPage = { _, page -> FoodPage(emptyList(), page, 0) },
) : FoodSearchRepository {
    val requests = mutableListOf<Pair<String, Int>>()

    override suspend fun search(
        keyword: String,
        page: Int,
    ): FoodPage {
        requests += keyword to page
        return respond(keyword, page)
    }

    companion object {
        fun food(
            id: Long,
            name: String = "음식$id",
        ) = Food(id, name, BigDecimal("140.0"), BigDecimal("19.98"), BigDecimal("4.84"), BigDecimal("4.55"))

        /** [total]개의 음식을 페이지 크기로 나눈 [page]번째 페이지 */
        fun pageOf(
            prefix: String,
            page: Int,
            total: Int,
        ): FoodPage {
            val from = page * FoodSearchRepository.PAGE_SIZE
            val ids = (from until minOf(from + FoodSearchRepository.PAGE_SIZE, total))
            return FoodPage(ids.map { food(it.toLong() + 1, "$prefix${it + 1}") }, page, total.toLong())
        }
    }
}
