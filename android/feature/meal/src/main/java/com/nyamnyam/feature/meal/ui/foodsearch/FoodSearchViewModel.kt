package com.nyamnyam.feature.meal.ui.foodsearch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.core.network.ApiException
import com.nyamnyam.feature.meal.data.FoodSearchRepository
import com.nyamnyam.feature.meal.data.model.Food
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * 음식 검색과 담기(REQ-MEAL-06). 앞뒤 공백을 지운 검색어가 한 글자 이상이면 입력이 멈춘 뒤 첫 페이지를 읽고(Q-MEAL-06),
 * "더 보기"로 다음 페이지를 붙인다. 새 입력은 진행 중인 요청을 취소하므로 늦게 온 이전 검색어의 결과가 화면을 덮지 않는다.
 * 담은 음식은 이 화면에만 있고 기기에 보관하지 않는다(ADR-0023).
 */
@HiltViewModel
class FoodSearchViewModel
    @Inject
    constructor(
        private val repository: FoodSearchRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(FoodSearchUiState())
        val uiState: StateFlow<FoodSearchUiState> = _uiState.asStateFlow()
        private var searchJob: Job? = null
        private var loadedPage = -1
        private var requestVersion = 0L

        fun onKeywordChanged(keyword: String) {
            val limitedKeyword = keyword.take(MAX_KEYWORD_LENGTH)
            _uiState.update { it.copy(keyword = limitedKeyword) }
            val query = limitedKeyword.trim()
            val state = _uiState.value
            // 앞뒤 공백만 바뀌었으면 보이는 결과가 그대로 맞으므로 다시 부르지 않는다
            if (query == state.searchedKeyword && !state.isLoading && state.failure?.page != 0) return
            searchJob?.cancel()
            if (query.isEmpty()) {
                requestVersion++
                loadedPage = -1
                _uiState.update {
                    it.copy(
                        searchedKeyword = null,
                        foods = emptyList(),
                        totalCount = 0,
                        isLoading = false,
                        isLoadingMore = false,
                        failure = null,
                    )
                }
                return
            }
            searchFirstPage(query, debounce = true)
        }

        fun onLoadMore() {
            val state = _uiState.value
            val query = state.searchedKeyword ?: return
            if (state.isLoading || state.isLoadingMore || !state.hasMore) return
            loadPage(query, loadedPage + 1)
        }

        fun onRetry() {
            val failure = _uiState.value.failure ?: return
            if (failure.page == 0) {
                val query = _uiState.value.keyword.trim()
                if (query.isNotEmpty()) searchFirstPage(query, debounce = false)
            } else {
                onLoadMore()
            }
        }

        fun onFoodToggled(food: Food) {
            _uiState.update { state ->
                val selected =
                    if (state.isSelected(food)) state.selectedFoods.filterNot { it.id == food.id } else state.selectedFoods + food
                state.copy(selectedFoods = selected)
            }
        }

        private fun searchFirstPage(
            query: String,
            debounce: Boolean,
        ) {
            searchJob?.cancel()
            val version = ++requestVersion
            _uiState.update { it.copy(isLoading = true, isLoadingMore = false, failure = null) }
            searchJob =
                viewModelScope.launch {
                    if (debounce) delay(DEBOUNCE_MILLIS)
                    load(query, page = 0, version = version)
                }
        }

        private fun loadPage(
            query: String,
            page: Int,
        ) {
            searchJob?.cancel()
            val version = ++requestVersion
            _uiState.update { it.copy(isLoadingMore = true, failure = null) }
            searchJob = viewModelScope.launch { load(query, page, version) }
        }

        private suspend fun load(
            query: String,
            page: Int,
            version: Long,
        ) {
            try {
                val result = repository.search(query, page)
                if (version != requestVersion) return
                loadedPage = page
                _uiState.update { state ->
                    // 페이지 사이에 목록이 바뀌어 같은 음식이 다시 와도 목록 키가 겹치지 않게 거른다
                    val foods = if (page == 0) result.foods else (state.foods + result.foods).distinctBy { it.id }
                    state.copy(
                        searchedKeyword = query,
                        foods = foods,
                        totalCount = result.totalCount,
                        isLoading = false,
                        isLoadingMore = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (version != requestVersion) return
                val reason =
                    if (e is ApiException &&
                        e.code == ApiException.NETWORK
                    ) {
                        FoodSearchFailureReason.NETWORK
                    } else {
                        FoodSearchFailureReason.OTHER
                    }
                _uiState.update {
                    val firstPage = page == 0
                    it.copy(
                        // 첫 페이지 실패는 이전 검색어의 결과를 지워, 입력한 검색어와 다른 결과가 남지 않게 한다
                        searchedKeyword = if (firstPage) null else it.searchedKeyword,
                        foods = if (firstPage) emptyList() else it.foods,
                        totalCount = if (firstPage) 0 else it.totalCount,
                        isLoading = false,
                        isLoadingMore = false,
                        failure = FoodSearchFailure(reason, page),
                    )
                }
            }
        }

        private companion object {
            /** 입력이 이만큼 멈추면 검색한다 */
            const val DEBOUNCE_MILLIS = 300L
            const val MAX_KEYWORD_LENGTH = 50
        }
    }
