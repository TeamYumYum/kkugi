package com.nyamnyam.feature.meal.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.NetworkJson
import com.nyamnyam.core.network.generated.model.ApiResponseFoodSearchResponse
import com.nyamnyam.core.network.service.MealService
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.math.BigDecimal

/** 플랜 S15P31E101-236의 인수 테스트 T1·T2. 서버 응답은 계약 모양의 JSON 문자열을 [NetworkJson]으로 읽어 만든다. */
class DefaultFoodSearchRepositoryTest {
    @Test
    fun searchMapsContractResponse() =
        runTest {
            val body =
                """{"success":true,"data":{"items":[""" +
                    """{"id":7,"name":"김밥","nutritionPer100g":{"kcal":140.0,"carbohydrateG":19.98,"proteinG":4.84,"fatG":4.55},""" +
                    """"servingGrams":230,"owned":false},""" +
                    """{"id":9,"name":"김치","nutritionPer100g":{"kcal":18,"carbohydrateG":3.1,"proteinG":1.4,"fatG":0.5},""" +
                    """"servingGrams":null,"owned":true}""" +
                    """],"page":0,"size":20,"totalElements":45}}"""
            val service = FakeMealService { Response.success(NetworkJson.decodeFromString<ApiResponseFoodSearchResponse>(body)) }

            val page = DefaultFoodSearchRepository(service).search("김", 0)

            assertEquals(listOf(Triple("김", 0, 20)), service.requests)
            assertEquals(listOf(7L, 9L), page.foods.map { it.id })
            assertEquals("김밥", page.foods[0].name)
            assertEquals(0, BigDecimal("140").compareTo(page.foods[0].kcalPer100g))
            assertEquals(0, BigDecimal("19.98").compareTo(page.foods[0].carbohydrateGPer100g))
            assertEquals(0, BigDecimal("4.84").compareTo(page.foods[0].proteinGPer100g))
            assertEquals(0, BigDecimal("4.55").compareTo(page.foods[0].fatGPer100g))
            assertEquals(0, page.page)
            assertEquals(45L, page.totalCount)
        }

    @Test
    fun networkFailureBecomesApiException() =
        runTest {
            val service = FakeMealService { throw IOException("offline") }

            try {
                DefaultFoodSearchRepository(service).search("김", 0)
                fail("ApiException을 던져야 한다")
            } catch (e: ApiException) {
                assertEquals(ApiException.NETWORK, e.code)
            }
        }

    private class FakeMealService(
        private val respond: suspend () -> Response<ApiResponseFoodSearchResponse>,
    ) : MealService {
        val requests = mutableListOf<Triple<String, Int, Int>>()

        override suspend fun saveMeal(request: com.nyamnyam.core.network.generated.model.MealSaveRequest) =
            throw UnsupportedOperationException("검색 테스트에서는 저장을 호출하지 않는다")

        override suspend fun searchFoods(
            keyword: String,
            page: Int,
            size: Int,
        ): Response<ApiResponseFoodSearchResponse> {
            requests += Triple(keyword, page, size)
            return respond()
        }

        override suspend fun listMealsByDate(date: String) = throw UnsupportedOperationException("검색 테스트에서는 날짜별 목록을 호출하지 않는다")
    }
}
