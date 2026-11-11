package com.nyamnyam.feature.meal.ui.foodsearch

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository.Companion.food
import com.nyamnyam.feature.meal.data.FakeFoodSearchRepository.Companion.pageOf
import com.nyamnyam.feature.meal.data.model.FoodPage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 플랜 S15P31E101-236의 인수 테스트 T3-T9. ViewModel은 Hilt 없이 생성자로 만든다(ADR-06). */
@OptIn(ExperimentalCoroutinesApi::class)
class FoodSearchViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        // viewModelScope는 Dispatchers.Main을 쓴다. 단위 테스트에서는 테스트 디스패처로 바꾼다
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun blankKeywordDoesNotSearch() =
        runTest {
            val repository = FakeFoodSearchRepository()
            val viewModel = FoodSearchViewModel(repository)

            viewModel.onKeywordChanged("  ")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(emptyList<Pair<String, Int>>(), repository.requests)
            assertNull(state.searchedKeyword)
            assertFalse(state.isLoading)
            assertNull(state.failure)
        }

    @Test
    fun oneCharacterSearchesFirstPage() =
        runTest {
            val repository = FakeFoodSearchRepository { keyword, page -> pageOf(keyword, page, total = 2) }
            val viewModel = FoodSearchViewModel(repository)

            viewModel.onKeywordChanged(" 김 ")
            assertTrue(viewModel.uiState.value.isLoading)
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf("김" to 0), repository.requests)
            assertEquals("김", state.searchedKeyword)
            assertEquals(listOf("김1", "김2"), state.foods.map { it.name })
            assertFalse(state.isLoading)
            assertFalse(state.hasMore)
        }

    @Test
    fun keywordIsLimitedToContractMaximum() =
        runTest {
            val repository = FakeFoodSearchRepository()
            val viewModel = FoodSearchViewModel(repository)

            viewModel.onKeywordChanged("가".repeat(51))
            advanceUntilIdle()

            assertEquals("가".repeat(50), viewModel.uiState.value.keyword)
            assertEquals(listOf("가".repeat(50) to 0), repository.requests)
        }

    @Test
    fun typingCancelsStaleSearch() =
        runTest {
            val repository = FakeFoodSearchRepository { keyword, page -> pageOf(keyword, page, total = 1) }
            val viewModel = FoodSearchViewModel(repository)

            viewModel.onKeywordChanged("김")
            viewModel.onKeywordChanged("김밥")
            advanceUntilIdle()

            assertEquals(listOf("김밥" to 0), repository.requests)
            assertEquals(
                listOf("김밥1"),
                viewModel.uiState.value.foods
                    .map { it.name },
            )
        }

    @Test
    fun lateCancelledResponseDoesNotReplaceNewSearch() =
        runTest {
            val oldResponse = CompletableDeferred<FoodPage>()
            val repository =
                FakeFoodSearchRepository { keyword, page ->
                    if (keyword == "김") withContext(NonCancellable) { oldResponse.await() } else pageOf(keyword, page, total = 1)
                }
            val viewModel = FoodSearchViewModel(repository)

            viewModel.onKeywordChanged("김")
            advanceTimeBy(300)
            runCurrent()
            viewModel.onKeywordChanged("라")
            advanceUntilIdle()
            assertEquals(
                listOf("라1"),
                viewModel.uiState.value.foods
                    .map { it.name },
            )

            oldResponse.complete(pageOf("김", page = 0, total = 1))
            advanceUntilIdle()
            assertEquals(
                listOf("라1"),
                viewModel.uiState.value.foods
                    .map { it.name },
            )
        }

    @Test
    fun loadMoreAppendsNextPage() =
        runTest {
            val repository = FakeFoodSearchRepository { keyword, page -> pageOf(keyword, page, total = 25) }
            val viewModel = FoodSearchViewModel(repository)
            viewModel.onKeywordChanged("밥")
            advanceUntilIdle()
            assertEquals(20, viewModel.uiState.value.foods.size)
            assertTrue(viewModel.uiState.value.hasMore)

            viewModel.onLoadMore()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals(listOf("밥" to 0, "밥" to 1), repository.requests)
            assertEquals(25, state.foods.size)
            assertFalse(state.hasMore)
            viewModel.onLoadMore()
            advanceUntilIdle()
            assertEquals(2, repository.requests.size)
        }

    @Test
    fun networkErrorThenRetrySucceeds() =
        runTest {
            var fail = true
            val repository =
                FakeFoodSearchRepository { keyword, page ->
                    if (fail) throw ApiException(status = null, code = ApiException.NETWORK)
                    pageOf(keyword, page, total = 1)
                }
            val viewModel = FoodSearchViewModel(repository)
            viewModel.onKeywordChanged("김")
            advanceUntilIdle()
            assertEquals(FoodSearchFailure(FoodSearchFailureReason.NETWORK, page = 0), viewModel.uiState.value.failure)

            fail = false
            viewModel.onRetry()
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertNull(state.failure)
            assertEquals(listOf("김1"), state.foods.map { it.name })
            assertEquals(listOf("김" to 0, "김" to 0), repository.requests)
        }

    @Test
    fun loadMoreFailureKeepsFirstPage() =
        runTest {
            var failNext = true
            val repository =
                FakeFoodSearchRepository { keyword, page ->
                    if (page == 1 && failNext) throw ApiException(status = 500, code = "INTERNAL_ERROR")
                    pageOf(keyword, page, total = 25)
                }
            val viewModel = FoodSearchViewModel(repository)
            viewModel.onKeywordChanged("밥")
            advanceUntilIdle()
            viewModel.onLoadMore()
            advanceUntilIdle()

            assertEquals(20, viewModel.uiState.value.foods.size)
            assertEquals(FoodSearchFailure(FoodSearchFailureReason.OTHER, page = 1), viewModel.uiState.value.failure)

            failNext = false
            viewModel.onRetry()
            advanceUntilIdle()

            assertEquals(listOf("밥" to 0, "밥" to 1, "밥" to 1), repository.requests)
            assertEquals(25, viewModel.uiState.value.foods.size)
            assertNull(viewModel.uiState.value.failure)
        }

    @Test
    fun clearingKeywordEmptiesResultsForNextOpen() =
        runTest {
            val gimbap = food(1, "김밥")
            val repository =
                FakeFoodSearchRepository { _, page -> FoodPage(listOf(gimbap), page, 1) }
            val viewModel = FoodSearchViewModel(repository)
            viewModel.onKeywordChanged("김")
            advanceUntilIdle()

            // M5를 닫거나 음식을 고르면 화면이 검색어를 비운다. 다음에 열 때 빈 입력에서 시작한다
            viewModel.onKeywordChanged("")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertEquals("", state.keyword)
            assertNull(state.searchedKeyword)
            assertTrue(state.foods.isEmpty())
            assertEquals(listOf("김" to 0), repository.requests)
        }
}
