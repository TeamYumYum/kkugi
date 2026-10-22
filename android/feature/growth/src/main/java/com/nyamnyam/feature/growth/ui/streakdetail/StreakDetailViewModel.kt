package com.nyamnyam.feature.growth.ui.streakdetail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nyamnyam.feature.growth.data.GrowthRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 기존 성장 조회를 사용한다. 재조회 실패 시 마지막으로 성공한 결과를 화면에 유지한다. */
@HiltViewModel
class StreakDetailViewModel
    @Inject
    constructor(
        private val repository: GrowthRepository,
    ) : ViewModel() {
        private val _uiState = MutableStateFlow(StreakDetailUiState())
        val uiState = _uiState.asStateFlow()
        private var loadJob: Job? = null

        init {
            onRefresh()
        }

        fun onRefresh() {
            loadJob?.cancel()
            loadJob =
                viewModelScope.launch {
                    _uiState.update { it.copy(isLoading = true, hasError = false) }
                    try {
                        val content = repository.loadSummary().toDetailContent()
                        _uiState.update { it.copy(isLoading = false, content = content) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        _uiState.update { it.copy(isLoading = false, hasError = true) }
                    }
                }
        }
    }
